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

internal data class ResultText(val output: String, val exit: Int)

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

internal suspend fun ConnectionChain.execute(command: String, seconds: Int = 30): ResultText =
    withTimeout(seconds * 1000L) {
        val ch = session.openChannel("exec") as ChannelExec
        try {
            val stream = ch.inputStream
            val errors = ch.extInputStream
            ch.setCommand(command)
            runInterruptible(Dispatchers.IO) { ch.connect(10000) }
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var wait = 4L
            while (true) {
                ensureActive()
                val done = ch.isClosed
                for (source in listOf(stream, errors)) {
                    while (source.available() > 0) {
                        ensureActive()
                        val n = source.read(buf, 0, minOf(source.available(), buf.size))
                        if (n <= 0) break
                        check(out.size() + n <= 1048576) { "Output exceeded 1 MiB" }
                        out.write(buf, 0, n)
                        wait = 4L
                    }
                }
                if (done) break
                // Quick commands return promptly. Long, quiet ones settle at the slower rate.
                delay(wait)
                wait = (wait * 2).coerceAtMost(50L)
            }
            ResultText(out.toString("UTF-8").trimEnd(), ch.exitStatus)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { ch.disconnect() }
        }
    }

internal val muxName = Regex("[a-zA-Z0-9_-]{1,64}")

internal fun muxCommand(name: String): String {
    require(muxName.matches(name))
    return "tmux new-session -A -s " + quote(name)
}
