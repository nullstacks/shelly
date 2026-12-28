package com.shelly.app.data

import com.jcraft.jsch.ChannelExec
import com.shelly.app.di.ServiceLocator
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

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

/** Runs a long-lived command and emits its output line by line. Cancel the collector to end it. */
internal fun ConnectionChain.stream(command: String, input: ByteArray? = null): Flow<String> = flow {
    val ch = session.openChannel("exec") as ChannelExec
    try {
        val lines = ch.inputStream.bufferedReader()
        ch.setCommand(command)
        ch.setInputStream(input?.inputStream())
        runInterruptible { ch.connect(10_000) }
        while (true) emit(runInterruptible { lines.readLine() } ?: break)
    } finally {
        ch.disconnect()
    }
}.flowOn(Dispatchers.IO)

/** Exec channels skip the login profile, so add the usual package manager locations. */
internal fun hostShell(script: String) = "sh -c " + quote(
    "PATH=\"\$PATH:/usr/local/bin:/opt/homebrew/bin:/opt/local/bin:/home/linuxbrew/.linuxbrew/bin:" +
        "\$HOME/.local/bin:\$HOME/.npm-global/bin:\$HOME/.bun/bin:\$HOME/.opencode/bin\"; export PATH; " + script)

internal val muxName = Regex("[a-zA-Z0-9_-]{1,64}")

/** Shows an agent's session without tmux's own bar, for as long as only this phone looks at it. */
internal object TmuxView {
    private val events = listOf("client-attached", "client-detached", "client-session-changed")
    // Gives everything back as soon as someone else could see it, or nobody does.
    private const val Restore = "if-shell -F \"#{&&:#{@shelly_clean},#{!=:#{session_attached},1}}\" \"set-option -qu status ; set-option -qu mouse ; set-option -qu @shelly_clean\""

    /**
     * Run once this phone shows the session of [pane]. Prints the phone's client in tmux.
     * [stale] is the client from before, which may still be there if its connection was lost.
     *
     * Hides the bar and lets a swipe scroll, but only where that can be undone without touching anything of the user's: the session has
     * no settings or hooks of its own for this, and tmux knows numbered hooks, which leave others alone.
     */
    fun clean(pane: String, stale: String = ""): String {
        val target = quote(pane)
        return (if (stale.isEmpty()) "" else "[ \"\$(tmux show-options -qv -t $target @shelly)\" = $stale ] || tmux list-clients -t $target -F '#{client_pid} #{client_name}' | while read -r p n; do " +
                "[ \"\$p\" != $stale ] || tmux detach-client -t \"\$n\"; done; ") +
            "if [ -n \"\$(tmux show-options -qv -t $target @shelly_clean)\" ] || { [ -z \"\$(tmux show-options -t $target status 2>/dev/null; tmux show-options -t $target mouse 2>/dev/null)\" ] && " +
            "! tmux show-hooks -t $target 2>/dev/null | grep -qE '^(${events.joinToString("|")})'; }; then { " +
            events.joinToString("") { "tmux set-hook -g '$it[77]' ${quote(Restore)} && " } +
            "tmux if-shell -F -t $target '#{==:#{session_attached},1}' ${quote("set-option -q -t '$pane' status off ; set-option -q -t '$pane' mouse on ; set-option -q -t '$pane' @shelly_clean 1")}; } 2>/dev/null; fi; " +
            "tmux show-options -qv -t $target @shelly"
    }
}

private val herdrName = Regex("herdr:([A-Za-z0-9._-]{1,64}):([A-Za-z0-9_-]{1,64})")

/** What a tab keeps to show a terminal in Herdr. The names of tmux sessions have no colon. */
internal fun herdrMux(session: String, terminal: String) = "herdr:$session:$terminal"

/** Whether [name] is something [muxCommand] can open. */
internal fun validMux(name: String) = muxName.matches(name) || herdrName.matches(name)

/** For people to read. */
internal fun muxLabel(name: String) = herdrName.matchEntire(name)?.let { match -> "Herdr" + match.groupValues[1].takeIf { it != "default" }?.let { " $it" }.orEmpty() } ?: "tmux $name"

internal fun muxCommand(name: String): String {
    // Shows this one terminal, without the rest of Herdr. Only one place can type into it, so take over.
    herdrName.matchEntire(name)?.destructured?.let { (session, terminal) -> return "herdr --session ${quote(session)} terminal attach ${quote(terminal)} --takeover" }
    require(muxName.matches(name))
    // Marks this client, so an agent's hook can tell the phone from someone at the computer.
    return "tmux new-session -A -s " + quote(name) + " \\; set -qF @shelly '#{client_pid}'"
}
