package com.shelly.app.data

import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*

/** Scope the heartbeat to the blocking JSch call, including stream wrappers and paused transfers. */
internal object TransferWatchdog {
    private val current = ThreadLocal<AtomicLong>()
    fun active() = current.get() != null
    fun progress() { current.get()?.set(System.nanoTime()) }

    suspend fun <T> watch(timeoutMs: Long = 90_000, abort: () -> Unit, work: () -> T): T = coroutineScope {
        val last = AtomicLong(System.nanoTime())
        val running = AtomicBoolean(true)
        val expired = AtomicBoolean(false)
        val guard = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            try {
                while (isActive) {
                    val remaining = timeoutMs - (System.nanoTime() - last.get()) / 1_000_000L
                    if (remaining <= 0) {
                        expired.set(true)
                        break
                    }
                    delay(remaining)
                }
            } finally {
                if (running.compareAndSet(true, false)) withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { abort() }
                }
            }
        }
        try {
            val result = runInterruptible(Dispatchers.IO) {
                current.set(last)
                try { work() } finally { current.remove() }
            }
            if (expired.get()) throw SocketTimeoutException("File operation stalled.")
            result
        } catch (e: Exception) {
            if (expired.get()) throw SocketTimeoutException("File operation stalled. Check the remote file before retrying.").apply { initCause(e) }
            throw e
        } finally {
            running.set(false)
            guard.cancel()
        }
    }
}
