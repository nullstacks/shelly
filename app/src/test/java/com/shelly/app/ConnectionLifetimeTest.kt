package com.shelly.app

import com.shelly.app.data.Challenges
import com.shelly.app.data.TransferWatchdog
import com.shelly.app.data.counted
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class ConnectionLifetimeTest {
    @Test fun cancellingFinalProgressStillClosesDestination() {
        var closed = false
        val sink = object : java.io.ByteArrayOutputStream() {
            override fun close() { closed = true }
        }
        assertThrows(java.io.InterruptedIOException::class.java) {
            sink.counted { false }.use { it.write(42) }
        }
        assertTrue(closed)
    }

    @Test fun cancelledLoginRemovesPrompt() = runBlocking {
        val login = Job()
        val prompt = Challenges.Prompt("test", "", arrayOf("code"), booleanArrayOf(false))
        val worker = async(Dispatchers.IO) { runCatching { Challenges.ask(prompt, login) } }
        try {
            withTimeout(3000) { Challenges.active.first { prompt in it } }
        } finally {
            login.cancel()
        }
        assertTrue(withTimeout(3000) { worker.await() }.exceptionOrNull() is CancellationException)
        assertTrue(prompt.reply.isCancelled)
        assertFalse(prompt in Challenges.active.value)
    }

    @Test fun onlyStalledTransfersAbort() = runBlocking {
        val closed = CountDownLatch(1)
        TransferWatchdog.watch(1000, closed::countDown) {
            assertTrue(TransferWatchdog.active())
            TransferWatchdog.progress()
        }
        assertEquals(1L, closed.count)
        val failure = runCatching {
            TransferWatchdog.watch(100, closed::countDown) { closed.await(4, TimeUnit.SECONDS) }
        }
        assertTrue(failure.exceptionOrNull() is SocketTimeoutException)
        assertEquals(0L, closed.count)
    }
}
