package com.shelly.app.data.agents

import com.shelly.app.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withPermit

/** Socket errors arrive as Java text. Anything else, such as a changed host key, already says what to do. */
internal fun linkProblem(failure: Exception): String = when {
    generateSequence<Throwable>(failure) { it.cause }.any { it is java.net.UnknownHostException } -> "This host’s address wasn’t found."
    com.shelly.app.ui.terminal.networkError(failure) -> "The host can’t be reached."
    else -> failure.message ?: "Couldn’t connect."
}

internal sealed interface LinkState {
    data object Idle : LinkState
    data object Connecting : LinkState
    data object Online : LinkState
    data class Offline(val message: String) : LinkState
}

internal class HostSlow : Exception("The host took too long to answer. Try again.")

internal class ImageProblem(message: String) : Exception(message)

internal const val ImageLimit = 32 * 1024 * 1024

/** A long run of base64 in quotes. Some hosts can't count higher than 255. */
private const val Embedded = "(;base64,|\")[A-Za-z0-9+/=]{200,}\""

/** One SSH connection to a host, shared by everything the agent screens ask of it. */
internal class AgentLink(
    val hostId: String,
    private val scope: CoroutineScope,
    private val script: String,
    /** Agents someone added themselves. */
    private val own: () -> List<AgentKind> = { emptyList() },
    private val connect: suspend () -> ConnectionChain,
) {
    private val chain = MutableStateFlow<ConnectionChain?>(null)
    private val current = MutableStateFlow<LinkState>(LinkState.Idle)
    val state = current.asStateFlow()
    private val screen = MutableStateFlow<HostSnapshot?>(null)
    /** Stays after a disconnect, so the last known sessions remain visible. */
    val snapshot = screen.asStateFlow()
    private var job: Job? = null
    private var closing: Job? = null

    fun start() {
        closing?.cancel()
        closing = null
        if (job?.isActive == true) return
        job = scope.launch { keepConnected() }
    }

    fun retry() {
        val previous = job
        job = scope.launch { previous?.cancelAndJoin(); keepConnected() }
    }

    /** Leaving a screen for a moment should not mean connecting again. */
    fun stopSoon(delayMillis: Long = 60_000) {
        if (closing?.isActive == true || job?.isActive != true) return
        closing = scope.launch { delay(delayMillis); stop() }
    }

    fun stop() {
        job?.cancel()
        job = null
        current.value = LinkState.Idle
    }

    private suspend fun keepConnected() {
        var failures = 0
        while (true) {
            current.value = LinkState.Connecting
            var open: ConnectionChain? = null
            try {
                open = connect()
                chain.value = open
                val lines = mutableListOf<String>()
                // A dead network can leave a read waiting forever. The helper speaks at least every five seconds.
                open.stream(hostShell("exec sh -s watch " + AgentKind.search(own()).joinToString(" ", transform = ::quote)), script.toByteArray()).timeout(kotlin.time.Duration.parse("25s")).collect { line ->
                    when (line) {
                        "." -> {
                            screen.value = withContext(Dispatchers.Default) { parseSnapshot(lines, own()) }
                            lines.clear()
                            failures = 0
                            current.value = LinkState.Online
                        }
                        "-" -> Unit
                        else -> lines += line
                    }
                }
                current.value = LinkState.Offline("The connection closed.")
            } catch (failure: Exception) {
                if (failure !is TimeoutCancellationException) currentCoroutineContext().ensureActive()
                current.value = LinkState.Offline(
                    if (failure is TimeoutCancellationException) "The host stopped responding." else linkProblem(failure))
                // A refused key or a changed fingerprint needs a person, not another try.
                if (open == null && !com.shelly.app.ui.terminal.networkError(failure)) return
            } finally {
                chain.value = null
                open?.let { withContext(NonCancellable + Dispatchers.IO) { it.close() } }
            }
            delay(1_000L * minOf(30, 1 shl minOf(failures++, 5)))
        }
    }

    private suspend fun open(): ConnectionChain = withTimeoutOrNull(20_000) { chain.filterNotNull().first() } ?: error("Not connected to this host.")

    /** Running out of time is a failure to report. As a cancellation it would end the caller without a word. */
    suspend fun run(command: String, seconds: Int = 30): ResultText = try { open().execute(hostShell(command), seconds) } catch (_: TimeoutCancellationException) {
        currentCoroutineContext().ensureActive()
        throw HostSlow()
    }

    /**
     * Rows of a transcript: the recent ones first, then new ones. "!" means the file was replaced.
     * Images are embedded in the message they came with. They stay on the host, each replaced with "@B64:row:number" for [image].
     */
    fun follow(path: String, rows: Int = 400): Flow<String> = flow {
        // Some rows repeat whole requests. Emptied, not removed, so that rows can still be counted.
        val strip = "LC_ALL=C sed -E -e '/\"type\":\"(api-request-blob|token_usage_record|token_count)\"/{' -e 's/.*//' -e 'b' -e '}' -e 's~$Embedded~\\1@B64@\"~g'"
        val number = "LC_ALL=C awk -v b=\"\$l\" '{ k = split(\$0, p, \"@B64@\"); if (k > 1) { s = p[1]; for (i = 2; i <= k; i++) s = s \"@B64:\" (NR + b) \":\" (i - 1) p[i]; \$0 = s } " +
            "if (length(\$0) > 0 && length(\$0) < 400000) print }'"
        emitAll(open().stream(hostShell("""
            f=${quote(path)}; s=0; l=0; i=; first=1
            while [ -f "${'$'}f" ]; do
              j=${'$'}(ls -i "${'$'}f")
              n=${'$'}(wc -c < "${'$'}f" | tr -d ' ')
              if [ "${'$'}n" -lt "${'$'}s" ] || [ "${'$'}j" != "${'$'}i" ]; then s=0; first=1; i=${'$'}j; fi
              if [ "${'$'}n" -gt "${'$'}s" ] && [ -z "${'$'}(tail -c +"${'$'}n" "${'$'}f" | head -c 1 | tr -d '\n')" ]; then
                if [ "${'$'}first" = 1 ]; then
                  echo '!'; t=${'$'}(head -c "${'$'}n" "${'$'}f" | wc -l | tr -d ' '); l=${'$'}((t > ${rows * 3} ? t - ${rows * 3} : 0))
                  head -c "${'$'}n" "${'$'}f" | tail -n ${rows * 3} | $strip | $number | tail -n $rows; l=${'$'}t; first=0
                else
                  tail -c +${'$'}((s + 1)) "${'$'}f" | head -c ${'$'}((n - s)) | $strip | $number
                  l=${'$'}((l + ${'$'}(tail -c +${'$'}((s + 1)) "${'$'}f" | head -c ${'$'}((n - s)) | wc -l)))
                fi
                echo '.' || exit 0
                s=${'$'}n
              fi
              echo '-' || exit 0
              sleep 1
            done
        """.trimIndent())))
    }

    private val loading = kotlinx.coroutines.sync.Semaphore(2)

    /** An image that [ref] names, see [imageRef]. [file] is the conversation it appears in. */
    suspend fun image(file: String, ref: String): ByteArray {
        if (ref.startsWith("data:")) return decode(ref.substringAfter(','))
        val place = Regex("@B64:(\\d+):(\\d+)").matchEntire(ref)?.destructured
        val command = if (place != null) {
            val (row, number) = place
            "[ -f ${quote(file)} ] || { echo '!gone'; exit; }; sed -n -e '${row}p' -e '${row}q' ${quote(file)} | LC_ALL=C grep -oE '$Embedded' | sed -n '${number}p' | sed -E -e 's/^(;base64,|\")//' -e 's/\"\$//'"
        } else {
            val path = if (ref.startsWith("~/")) "\"\$HOME\"/" + quote(ref.drop(2)) else quote(ref)
            "[ -f $path ] || { echo '!gone'; exit; }; [ \"\$(wc -c < $path)\" -le $ImageLimit ] || { echo '!large'; exit; }; base64 < $path"
        }
        return loading.withPermit {
            withTimeout(60_000) {
                val bytes = java.io.ByteArrayOutputStream()
                open().stream(hostShell(command)).collect { line ->
                    if (line == "!gone") throw ImageProblem("Image no longer on the host")
                    if (line == "!large" || bytes.size() > ImageLimit) throw ImageProblem("Image is larger than 32 MB")
                    bytes.write(decode(line))
                }
                if (bytes.size() == 0) throw ImageProblem("Image no longer on the host")
                bytes.toByteArray()
            }
        }
    }

    private fun decode(text: String): ByteArray = try { android.util.Base64.decode(text, android.util.Base64.DEFAULT) } catch (_: IllegalArgumentException) { throw ImageProblem("Can’t show this image") }

    /** The conversation of a subagent that the one in [file] started. Null while it has none. */
    suspend fun child(file: String, ref: String): String? {
        if (ref.startsWith("/")) return ref
        val id = ref.substringAfter(':').takeIf { Regex("[A-Za-z0-9_-]+").matches(it) } ?: return null
        val folder = if ("/subagents/" in file) file.substringBeforeLast('/') else file.removeSuffix(".jsonl") + "/subagents"
        if (ref.startsWith("agent:")) return "$folder/agent-$id.jsonl"
        val found = run("cd ${quote(folder)} 2>/dev/null && grep -lF ${quote("\"$id\"")} agent-*.meta.json 2>/dev/null | head -n 1; true", 20).output.trim()
        return found.takeIf { it.endsWith(".meta.json") }?.let { "$folder/" + it.removeSuffix(".meta.json") + ".jsonl" }
    }

    /**
     * Pastes [text] into the agent's prompt and presses Enter. The host checks first that a shell isn't what would receive it,
     * because then the message would run as a command.
     */
    /** [last] is the message sent before this one. Stopped early, an agent puts it back in its input box, where the new one would join it. */
    suspend fun send(pane: AgentPane, text: String, last: String = ""): String? {
        val target = quote(pane.pane)
        val erase = if (last.isEmpty()) "" else {
            val view = run("tmux display-message -p -t $target '#{cursor_x} #{cursor_y}'; tmux capture-pane -p -t $target", 15).output.lines()
            leftOver(view, last).takeIf { it > 0 }?.let { "tmux send-keys -N $it -t $target BSpace; sleep 0.2; " }.orEmpty()
        }
        // With a menu open, the text would be lost and Enter would choose something unseen.
        val menu = "tmux capture-pane -p -t $target | grep -v '^ *$' | tail -n 4 | grep -qiE 'to (confirm|select|choose|decline)|esc to cancel|(enter|esc) (confirm|skip|cancel)' && exit 92; "
        val result = run(guard(pane) + menu + erase + "tmux set-buffer -b shelly-send -- ${quote(text)} && tmux paste-buffer -p -r -d -b shelly-send -t $target && sleep 0.3 && tmux send-keys -t $target Enter")
        return problem(result)
    }

    /** What to type to start [kind] in its full screen, or to go on with its last conversation. Changes no settings. */
    suspend fun startCommand(kind: AgentKind, resume: Boolean = false): String {
        // Agents that don't know a variable ignore it. An option they don't know would stop them.
        val base = when (kind) {
            AgentKind.Claude -> variable("CLAUDE_CODE_NO_FLICKER") + "claude"
            AgentKind.Hermes -> variable("HERMES_TUI") + "hermes"
            AgentKind.Codex -> {
                val help = run("codex --help 2>/dev/null | grep -oE -e '--no-(daemon|alt-screen)'; true", 20).output
                // Newer versions share one background process, whose hooks can't tell which terminal they are for.
                "codex" + (if ("--no-daemon" in help) " --no-daemon" else "") + (if ("--no-alt-screen" in help) " -c tui.alternate_screen=always" else "")
            }
            else -> kind.command
        }
        return base + kind.resume?.takeIf { resume }?.let { " $it" }.orEmpty()
    }

    /** Typed before a command. The C shells can't do that. */
    private suspend fun variable(name: String) = if (run("case \"\$SHELL\" in *csh) exit 1;; esac", 20).exit == 0) "$name=1 " else ""

    /**
     * Waits until a program other than the shell is in front in [pane], and in the full screen, with something on it, if [kind] has one.
     * Gives an agent that starts with a question outside it a moment. False when nothing came.
     */
    suspend fun awaitAgent(pane: AgentPane, kind: AgentKind): Boolean = run(
        "i=0; n=0; while [ \$i -lt 80 ]; do i=\$((i+1)); case \"\$(tmux display-message -p -t ${quote(pane.pane)} '#{pane_current_command} #{alternate_on}')\" in " +
            "*' 1') tmux capture-pane -p -t ${quote(pane.pane)} | grep -q '[^ ]' && exit 0;; '') exit 1;; ${Shells.joinToString("|") { "'$it '*" }}) n=0;; *) n=\$((n+1)); [ \$n -lt ${if (kind.fullscreen) 12 else 2} ] || exit 0;; esac; sleep 0.25 2>/dev/null || sleep 1; done; exit 1", 95).exit == 0

    /** Leaves the scrolled view that tmux opens on a swipe. Keys would go to it instead of the agent. */
    suspend fun leaveScroll(pane: AgentPane) { run(unscroll(pane), 15) }
    private fun unscroll(pane: AgentPane) = "[ \"\$(tmux display-message -p -t ${quote(pane.pane)} '#{pane_in_mode}')\" != 1 ] || tmux send-keys -t ${quote(pane.pane)} -X cancel; "

    /** Interrupts the agent, with the keys each one uses for that. */
    suspend fun stop(pane: AgentPane): String? {
        val target = quote(pane.pane)
        return problem(run(guard(pane) + when (pane.kind) {
            AgentKind.OpenCode -> "tmux send-keys -t $target Escape; sleep 0.3; tmux send-keys -t $target Escape"
            else -> "tmux send-keys -t $target Escape"
        }))
    }

    /** [key] is a tmux key name, such as Escape or BTab. */
    suspend fun press(pane: AgentPane, key: String): String? = problem(run(guard(pane) + "tmux send-keys -t ${quote(pane.pane)} ${quote(key)}"))

    private fun guard(pane: AgentPane) =
        "case \"\$(tmux display-message -p -t ${quote(pane.pane)} '#{pid} #{pane_current_command}')\" in " +
            // A shell in front may be running a script that is, or starts, the agent. Waiting for a command, it has no script.
            "'${pane.server} '*) ;; *) exit 91;; esac; case \"\$(tmux display-message -p -t ${quote(pane.pane)} '#{pane_current_command}')\" in ${Shells.joinToString("|")}) " +
            "ps -t \"\$(tmux display-message -p -t ${quote(pane.pane)} '#{pane_tty}' | sed 's|^/dev/||')\" -o stat= -o args= | " +
            "awk '\$1 ~ /[+]/ && (\$2 !~ /^-?([^ ]*\\/)?(${Shells.joinToString("|")})\$/ || (NF > 2 && \$3 !~ /^-/)) { found = 1 } END { exit !found }' || exit 91;; esac; " + unscroll(pane) +
            // A keyboard on a small phone can leave the window a line or two high. With nobody watching, give it room again.
            "case \"\$(tmux display-message -p -t ${quote(pane.pane)} '#{session_attached} #{window_height}')\" in '0 '?|'0 1'?) " +
            "tmux resize-window -t ${quote(pane.pane)} -x 80 -y 40; tmux set-option -wu -t ${quote(pane.pane)} window-size; sleep 0.3;; esac; "

    private fun problem(result: ResultText) = when (result.exit) {
        0 -> null
        91 -> "The agent isn’t running in this session anymore. Nothing was sent."
        92 -> "The agent is showing a menu. Answer it in the terminal first, then send this."
        else -> "Couldn’t reach the session. ${result.output.take(200)}".trim()
    }

    /** What the pane shows now, with [history] earlier lines. */
    suspend fun screen(pane: AgentPane, history: Int = 0): String =
        run("tmux capture-pane -p -J -t ${quote(pane.pane)}" + (if (history > 0) " -S -$history" else ""), 15).output.trimEnd()

    /** Opens a port on this phone that leads to [port] on the host. It closes with the connection. */
    suspend fun forward(port: Int): Int {
        val link = open()
        return withContext(Dispatchers.IO) { link.session.setPortForwardingL("127.0.0.1", 0, "localhost", port) }
    }

    suspend fun closeForward(local: Int) {
        val link = chain.value ?: return
        withContext(Dispatchers.IO) { runCatching { link.session.delPortForwardingL("127.0.0.1", local) } }
    }

    suspend fun answer(ask: AgentAsk, decision: String): String? {
        require(Regex("[0-9.]+").matches(ask.id))
        // Only while the hook still waits. ln fails if another phone answered first.
        val result = run("cd \"\$HOME/.shelly/run\" && umask 077 && [ -f ask/${ask.id} ] && printf %s ${quote(decision)} > answer/${ask.id}.new.\$\$ && " +
            "ln answer/${ask.id}.new.\$\$ answer/${ask.id}; r=\$?; rm -f answer/${ask.id}.new.\$\$; exit \$r")
        return if (result.exit == 0) null else "This was already answered, or the agent stopped waiting."
    }
}

/**
 * How many characters to delete when [last] is back in the input box, or 0. [view] is the cursor position, then the screen.
 * Only counts when the cursor stands right after the end of it, so that anything else typed there stays.
 */
internal fun leftOver(view: List<String>, last: String): Int {
    val (x, y) = view.firstOrNull()?.trim()?.split(' ')?.mapNotNull(String::toIntOrNull)?.takeIf { it.size == 2 } ?: return 0
    val text = last.trim()
    val row = view.getOrNull(y + 1)?.take(x)?.trimStart { !it.isLetterOrDigit() }?.trimEnd().orEmpty()
    val size = text.codePointCount(0, text.length)
    return if (size <= 2_000 && row.length >= minOf(4, text.length) && row.isNotEmpty() && text.endsWith(row)) size else 0
}
