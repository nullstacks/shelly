package com.shelly.app.data.agents

import com.shelly.app.data.herdrMux
import com.shelly.app.data.quote
import org.json.JSONObject

/** The program that keeps agents running on a host. Everything here is a script for the host's shell. 91 as its result means the agent is gone, 92 that a menu is open. */
internal sealed interface AgentRuntime {
    val name: String
    /** What the end of a session says it does. */
    val closes: String

    /** The screen before a message is sent, for [leftOver]. */
    fun look(pane: AgentPane): String
    fun leftOver(view: List<String>, last: String): Int
    /** Pastes [text] and presses Enter, after deleting [erase] characters. */
    fun send(pane: AgentPane, text: String, erase: Int): String
    fun press(pane: AgentPane, key: String): String
    fun stop(pane: AgentPane): String
    fun screen(pane: AgentPane, history: Int): String
    /** Waits until [kind] has taken over [pane] and drawn something. */
    fun await(pane: AgentPane, kind: AgentKind): String
    /** Goes back to the newest text, or empty if that isn't needed. */
    fun unscroll(pane: AgentPane): String
    fun bringUp(pane: AgentPane): String
    /** Types [command] into the shell that the agent left. */
    fun resume(pane: AgentPane, kind: AgentKind, command: String): String
    fun rename(pane: AgentPane, name: String): String
    fun end(pane: AgentPane): String
}

private const val Menu = "grep -v '^ *$' | tail -n 4 | grep -qiE 'to (confirm|select|choose|decline)|esc to cancel|(enter|esc) (confirm|skip|cancel)' && exit 92; "

internal object TmuxRuntime : AgentRuntime {
    override val name = "tmux"
    override val closes = "the tmux session"

    override fun look(pane: AgentPane) = "tmux display-message -p -t ${quote(pane.pane)} '#{cursor_x} #{cursor_y}'; tmux capture-pane -p -t ${quote(pane.pane)}"
    override fun leftOver(view: List<String>, last: String) = com.shelly.app.data.agents.leftOver(view, last)

    override fun send(pane: AgentPane, text: String, erase: Int): String {
        val target = quote(pane.pane)
        // With a menu open, the text would be lost and Enter would choose something unseen.
        return guard(pane) + "tmux capture-pane -p -t $target | " + Menu + (if (erase > 0) "tmux send-keys -N $erase -t $target BSpace; sleep 0.2; " else "") +
            "tmux set-buffer -b shelly-send -- ${quote(text)} && tmux paste-buffer -p -r -d -b shelly-send -t $target && sleep 0.3 && tmux send-keys -t $target Enter"
    }

    override fun press(pane: AgentPane, key: String) = guard(pane) + "tmux send-keys -t ${quote(pane.pane)} ${quote(key)}"

    override fun stop(pane: AgentPane): String {
        val target = quote(pane.pane)
        return guard(pane) + when (pane.kind) {
            AgentKind.OpenCode -> "tmux send-keys -t $target Escape; sleep 0.3; tmux send-keys -t $target Escape"
            else -> "tmux send-keys -t $target Escape"
        }
    }

    override fun screen(pane: AgentPane, history: Int) = "tmux capture-pane -p -J -t ${quote(pane.pane)}" + if (history > 0) " -S -$history" else ""

    override fun await(pane: AgentPane, kind: AgentKind) =
        "i=0; n=0; while [ \$i -lt 80 ]; do i=\$((i+1)); case \"\$(tmux display-message -p -t ${quote(pane.pane)} '#{pane_current_command} #{alternate_on}')\" in " +
            "*' 1') tmux capture-pane -p -t ${quote(pane.pane)} | grep -q '[^ ]' && exit 0;; '') exit 1;; ${Shells.joinToString("|") { "'$it '*" }}) n=0;; *) n=\$((n+1)); [ \$n -lt ${if (kind.fullscreen) 12 else 2} ] || exit 0;; esac; sleep 0.25 2>/dev/null || sleep 1; done; exit 1"

    override fun unscroll(pane: AgentPane) = "[ \"\$(tmux display-message -p -t ${quote(pane.pane)} '#{pane_in_mode}')\" != 1 ] || tmux send-keys -t ${quote(pane.pane)} -X cancel; "

    override fun bringUp(pane: AgentPane) = unscroll(pane) + "tmux select-window -t ${quote(pane.pane)}; tmux select-pane -t ${quote(pane.pane)}"

    override fun resume(pane: AgentPane, kind: AgentKind, command: String): String {
        val target = quote(pane.pane)
        return "case \"\$(tmux display-message -p -t $target '#{pane_current_command}')\" in ${Shells.joinToString("|")}) ${mark(target, kind)}tmux send-keys -t $target ${quote("clear; $command")} Enter;; *) exit 91;; esac"
    }

    override fun rename(pane: AgentPane, name: String) = "tmux rename-session -t ${quote("=" + pane.session)} ${quote(name)}"
    override fun end(pane: AgentPane) = "tmux kill-session -t ${quote("=" + pane.session)}"

    /** Names the agent on its pane, because someone's own agent may run under any name. Older versions of tmux have no options for panes. */
    fun mark(target: String, kind: AgentKind): String = if (!kind.custom) "" else
        "{ tmux set-option -p -t $target @shelly_agent ${kind.id} 2>/dev/null || tmux set-option -w -t $target @shelly_agent ${kind.id}; } && "

    private fun guard(pane: AgentPane) =
        "case \"\$(tmux display-message -p -t ${quote(pane.pane)} '#{pid} #{pane_current_command}')\" in " +
            // A shell in front may be running a script that is, or starts, the agent. Waiting for a command, it has no script.
            "'${pane.server} '*) ;; *) exit 91;; esac; case \"\$(tmux display-message -p -t ${quote(pane.pane)} '#{pane_current_command}')\" in ${Shells.joinToString("|")}) " +
            "ps -t \"\$(tmux display-message -p -t ${quote(pane.pane)} '#{pane_tty}' | sed 's|^/dev/||')\" -o stat= -o args= | " +
            "awk '\$1 ~ /[+]/ && (\$2 !~ /^-?([^ ]*\\/)?(${Shells.joinToString("|")})\$/ || (NF > 2 && \$3 !~ /^-/)) { found = 1 } END { exit !found }' || exit 91;; esac; " + unscroll(pane) +
            // A keyboard on a small phone can leave the window a line or two high. With nobody watching, give it room again.
            "case \"\$(tmux display-message -p -t ${quote(pane.pane)} '#{session_attached} #{window_height}')\" in '0 '?|'0 1'?) " +
            "tmux resize-window -t ${quote(pane.pane)} -x 80 -y 40; tmux set-option -wu -t ${quote(pane.pane)} window-size; sleep 0.3;; esac; "
}

internal object HerdrRuntime : AgentRuntime {
    override val name = "Herdr"
    override val closes = "the pane in Herdr"

    fun herdr(session: String) = "herdr --session ${quote(session)}"
    private fun herdr(pane: AgentPane) = herdr(pane.session)

    /** The newest text, also while someone has scrolled up, which "visible" would follow. */
    override fun look(pane: AgentPane) = "${herdr(pane)} pane read ${quote(pane.pane)} --source detection"

    /** Herdr doesn't say where the cursor is. The input box is near the end of the screen. */
    override fun leftOver(view: List<String>, last: String): Int {
        val text = last.trim()
        val end = text.lines().last().trim()
        val rows = view.map(String::trim).filter(String::isNotEmpty).takeLast(6).map { row -> row.trim { !it.isLetterOrDigit() && it !in ".!?)\"'" } }
        val size = text.codePointCount(0, text.length)
        return if (size <= 2_000 && end.length >= 4 && rows.any { it.length >= 4 && end.trimStart { char -> !char.isLetterOrDigit() }.endsWith(it) }) size else 0
    }

    override fun send(pane: AgentPane, text: String, erase: Int): String {
        val target = quote(pane.pane)
        val command = herdr(pane)
        // Herdr would read a message that starts with a dash as an option.
        val message = if (text.startsWith("-")) " $text" else text
        // Several lines are one message only for a program that knows about pasting. Nearly all agents do.
        val typed = if ('\n' in text) "\u001b[200~$text\u001b[201~" else message
        // Herdr refuses by itself while it sees the agent ask something, but it doesn't know every menu.
        return guard(pane) + "${look(pane)} | " + Menu + (if (erase > 0) "$command pane send-text $target \"\$(printf '%${erase}s' '' | tr ' ' '\\177')\"; sleep 0.2; " else "") +
            "r=\$($command agent prompt $target ${quote(message)} 2>&1) && exit 0; case \$r in *agent_blocked*) exit 92;; *agent_not_found*) ;; *) printf %s \"\$r\"; exit 1;; esac; " +
            "$command pane send-text $target ${quote(typed)} && sleep 0.3 && $command pane send-keys $target enter"
    }

    override fun press(pane: AgentPane, key: String) = guard(pane) + "${herdr(pane)} pane send-keys ${quote(pane.pane)} ${quote(key(key))}"

    /** [name] is what tmux calls the key. */
    fun key(name: String) = when (name) { "Escape" -> "esc"; "BTab" -> "shift+tab"; "BSpace" -> "backspace"; else -> name.lowercase() }

    override fun stop(pane: AgentPane): String {
        val escape = "${herdr(pane)} pane send-keys ${quote(pane.pane)} esc"
        return guard(pane) + if (pane.kind == AgentKind.OpenCode) "$escape; sleep 0.3; $escape" else escape
    }

    override fun screen(pane: AgentPane, history: Int) = if (history > 0) "${herdr(pane)} pane read ${quote(pane.pane)} --source recent-unwrapped --lines ${history + 50}" else look(pane)

    override fun await(pane: AgentPane, kind: AgentKind) = "i=0; n=0; while [ \$i -lt 80 ]; do i=\$((i+1)); " + front(pane, "exit 1") +
        "if $Waiting; then n=0; else n=\$((n+1)); [ \$n -lt 3 ] || ! ${look(pane)} | grep -q '[^ ]' || exit 0; fi; sleep 0.25 2>/dev/null || sleep 1; done; exit 1"

    override fun unscroll(pane: AgentPane) = ""
    override fun bringUp(pane: AgentPane) = ""

    override fun resume(pane: AgentPane, kind: AgentKind, command: String) = front(pane) + "$Waiting || exit 91; " + run(pane.session, pane.pane, kind, command)

    /** Types [command] into the shell in [pane]. */
    fun run(session: String, pane: String, kind: AgentKind, command: String) =
        // Herdr tells the agents it knows from their screen. Someone's own needs a mark.
        (if (kind.custom) "${herdr(session)} pane report-metadata ${quote(pane)} --source shelly --token shelly_agent=${kind.id} >/dev/null && " else "") +
            "${herdr(session)} pane run ${quote(pane)} ${quote("clear; $command")}"

    override fun rename(pane: AgentPane, name: String) = "${herdr(pane)} pane rename ${quote(pane.pane)} ${quote(name)}"
    override fun end(pane: AgentPane) = same(pane) + "${herdr(pane)} pane close ${quote(pane.pane)}"

    /** Herdr gives a pane that comes back after a restart a new terminal. */
    private fun same(pane: AgentPane) = "case \"\$(${herdr(pane)} pane get ${quote(pane.pane)} 2>/dev/null)\" in *'\"terminal_id\":\"${pane.terminal}\"'*) ;; *) exit 91;; esac; "

    private fun front(pane: AgentPane, gone: String = "exit 91") = "p=\$(${herdr(pane)} pane process-info --pane ${quote(pane.pane)} 2>/dev/null) || $gone; " +
        "f=\${p#*'\"foreground_process_group_id\":'}; f=\${f%%[!0-9]*}; s=\${p#*'\"shell_pid\":'}; s=\${s%%[!0-9]*}; c=\${p#*'\"name\":\"'}; c=\${c%%'\"'*}; "

    /** A shell is in front that waits for a command. While it runs one, that is in front instead. */
    private val Waiting = "{ [ \"\$f\" = \"\$s\" ] && case \"\${c#-}\" in ${Shells.joinToString("|")}) true;; *) false;; esac; }"

    private fun guard(pane: AgentPane) = same(pane) + front(pane) + "! $Waiting || exit 91; "
}

/** The panes in Herdr's answer to "pane list". [front] gives the terminal, the program in front and the agent of one that Herdr knows none in. */
internal fun herdrPanes(session: String, text: String, front: (pane: String, mark: String) -> Triple<String, String, AgentKind?>): List<AgentPane> {
    val list = runCatching { JSONObject(text).getJSONObject("result").getJSONArray("panes") }.getOrNull() ?: return emptyList()
    return (0 until list.length()).mapNotNull { list.optJSONObject(it) }.mapNotNull { row ->
        val id = row.optString("pane_id")
        val terminal = row.optString("terminal_id")
        if (!Regex("[A-Za-z0-9._:-]+").matches(id) || !com.shelly.app.data.validMux(herdrMux(session, terminal))) return@mapNotNull null
        val known = AgentKind.fromHerdr(row.optString("agent"))
        val (tty, command, found) = front(id, row.optJSONObject("tokens")?.optString("shelly_agent").orEmpty())
        val folder = row.optString("foreground_cwd").ifEmpty { row.optString("cwd") }
        AgentPane("herdr-$session", id, session, tty, false, folder, row.optString("terminal_title_stripped").ifEmpty { row.optString("terminal_title") }, known ?: found, command,
            terminal = terminal, status = if (known != null) row.optString("agent_status") else "", label = row.optString("label").trim())
    }
}

/** Which of Herdr's sessions to start an agent in, and whether that one runs. */
internal fun herdrSession(text: String): Pair<String, Boolean>? {
    val list = runCatching { JSONObject(text).getJSONArray("sessions") }.getOrNull() ?: return null
    val all = (0 until list.length()).mapNotNull { list.optJSONObject(it) }.filter { com.shelly.app.data.validMux(herdrMux(it.optString("name"), "t")) }
    val chosen = all.firstOrNull { it.optBoolean("running") && it.optBoolean("default") } ?: all.firstOrNull { it.optBoolean("running") } ?: return "default" to false
    return chosen.getString("name") to true
}
