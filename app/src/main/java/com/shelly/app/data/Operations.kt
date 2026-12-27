package com.shelly.app.data

import com.jcraft.jsch.ChannelExec
import com.shelly.app.di.ServiceLocator
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*

internal val storage
    get() = ServiceLocator.aiStore as LocalShellStore
internal val device
    get() = ServiceLocator.repo as DeviceShellRepository

internal fun quote(value: String) = "'" + value.replace("'", "'\\''") + "'"

internal data class ResultText(val output: String, val exit: Int, val timedOut: Boolean = false)

/** Keeps the start and end of long output, so a noisy command cannot fill memory. */
internal class ClippedOutput(private val limit: Int) {
    private val head = ByteArrayOutputStream()
    private var tail = ByteArrayOutputStream()
    private var skipped = 0L

    fun write(bytes: ByteArray, count: Int) {
        val first = minOf(count, limit / 2 - head.size()).coerceAtLeast(0)
        head.write(bytes, 0, first)
        tail.write(bytes, first, count - first)
        if (tail.size() > limit) {
            val all = tail.toByteArray()
            tail = ByteArrayOutputStream().apply { write(all, all.size - limit / 2, limit / 2) }
            skipped += all.size - limit / 2
        }
    }

    override fun toString(): String {
        val gap = if (skipped > 0) "\n… $skipped bytes skipped …\n" else ""
        // Join before decoding when nothing was skipped, so a character on the boundary stays whole.
        return if (skipped > 0) head.toString("UTF-8") + gap + tail.toString("UTF-8")
        else (head.toByteArray() + tail.toByteArray()).toString(Charsets.UTF_8)
    }
}

internal suspend fun DeviceShellRepository.execute(
    id: String,
    command: String,
    seconds: Int = 30,
): ResultText =
    withTimeout(seconds * 1000L) {
        val chain = ssh.connect(id, ServiceLocator.hostTrust::confirm)
        try {
            chain.execute(command, seconds)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { chain.close() }
        }
    }

/**
 * With [clip] set, long output keeps its start and end, and reaching the time limit returns what was read so far.
 * SSH can ask a remote command to stop but cannot prove that it did.
 */
internal suspend fun ConnectionChain.execute(command: String, seconds: Int = 30, clip: Int = 0): ResultText =
    withTimeout(seconds * 1000L + if (clip > 0) 15_000L else 0L) {
        val ch = session.openChannel("exec") as ChannelExec
        try {
            val stream = ch.inputStream
            val errors = ch.extInputStream
            ch.setCommand(command)
            runInterruptible(Dispatchers.IO) { ch.connect(10000) }
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            val clipped = if (clip > 0) ClippedOutput(clip) else null
            val deadline = System.nanoTime() + seconds * 1_000_000_000L
            var wait = 4L
            while (true) {
                ensureActive()
                val done = ch.isClosed
                for (source in listOf(stream, errors)) {
                    while (source.available() > 0) {
                        ensureActive()
                        val n = source.read(buf, 0, minOf(source.available(), buf.size))
                        if (n <= 0) break
                        if (clipped != null) {
                            clipped.write(buf, n)
                            if (System.nanoTime() > deadline) break
                        } else {
                            check(out.size() + n <= 1048576) { "Output exceeded 1 MiB" }
                            out.write(buf, 0, n)
                        }
                        wait = 4L
                    }
                }
                if (done) break
                if (clipped != null && System.nanoTime() > deadline)
                    return@withTimeout ResultText(clipped.toString().trimEnd(), -1, timedOut = true)
                // Quick commands return promptly. Long, quiet ones settle at the slower rate.
                delay(wait)
                wait = (wait * 2).coerceAtMost(50L)
            }
            ResultText((clipped?.toString() ?: out.toString("UTF-8")).trimEnd(), ch.exitStatus)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                if (clip > 0 && !ch.isClosed) runCatching { ch.sendSignal("TERM") }
                ch.disconnect()
            }
        }
    }

internal val muxName = Regex("[a-zA-Z0-9_-]{1,64}")

internal fun muxCommand(name: String): String {
    require(muxName.matches(name))
    return "tmux new-session -A -s " + quote(name)
}
