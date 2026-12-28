package com.shelly.app.data.agents

import com.shelly.app.data.herdrMux
import org.json.JSONObject

/**
 * A coding agent Shelly recognizes in tmux or Herdr. [chat] agents have a transcript reader and hooks. The others show their terminal.
 * [names] are other names of its program, and [packages] parts of the path of a script that starts it.
 * [fullscreen] agents can use the terminal's alternate screen. [resume] goes on with the last conversation.
 */
internal data class AgentKind(
    val id: String, val label: String, val command: String, val chat: Boolean = false, val fullscreen: Boolean = false,
    val resume: String? = null, val names: List<String> = emptyList(), val packages: List<String> = emptyList(), val custom: Boolean = false,
) {
    /** The program itself, without its options or the variables before it. */
    val program get() = command.split(' ').firstOrNull { it.isNotEmpty() && !variable.containsMatchIn(it) }.orEmpty()

    /** Reports through a plugin of Shelly's, which also takes simpler answers than the agents with hooks. */
    val plugin get() = this == Pi || this == OpenCode

    private fun called(name: String) = if (custom) name == program.substringAfterLast('/') else name == command || name in names

    companion object {
        private val variable = Regex("^[A-Za-z_][A-Za-z0-9_]*=")
        val Claude = AgentKind("claude", "Claude Code", "claude", chat = true, fullscreen = true, resume = "--continue", packages = listOf("claude-code"))
        val Codex = AgentKind("codex", "Codex", "codex", chat = true, fullscreen = true, resume = "resume --last", packages = listOf("openai/codex"))
        val OpenCode = AgentKind("opencode", "OpenCode", "opencode", chat = true, fullscreen = true, resume = "--continue", packages = listOf("opencode-ai"))
        val Pi = AgentKind("pi", "Pi", "pi", chat = true, fullscreen = true, resume = "--continue", packages = listOf("pi-coding-agent"))
        val Hermes = AgentKind("hermes", "Hermes", "hermes", fullscreen = true, resume = "--continue")

        /** The ones Shelly knows, in the order they are offered. */
        val entries = listOf(Claude, Codex, OpenCode, Pi, Hermes,
            AgentKind("gemini", "Gemini CLI", "gemini", resume = "--resume latest", packages = listOf("gemini-cli")),
            AgentKind("cursor-agent", "Cursor", "cursor-agent", packages = listOf("cursor-agent")),
            AgentKind("copilot", "Copilot CLI", "copilot", packages = listOf("github/copilot")),
            AgentKind("qwen", "Qwen Code", "qwen", fullscreen = true, resume = "--continue", packages = listOf("qwen-code")),
            AgentKind("kimi", "Kimi Code", "kimi", resume = "--continue", packages = listOf("kimi-code")),
            AgentKind("crush", "Crush", "crush", fullscreen = true, resume = "--continue", packages = listOf("charmland/crush")),
            AgentKind("droid", "Droid", "droid", resume = "--resume --last"),
            AgentKind("kilo", "Kilo", "kilo", fullscreen = true, resume = "--continue", packages = listOf("kilocode/cli")),
            AgentKind("cline", "Cline", "cline", names = listOf(".cline")),
            AgentKind("amp", "Amp", "amp", packages = listOf("sourcegraph/amp", "ampcode/cli")),
            AgentKind("goose", "Goose", "goose"),
            AgentKind("aider", "Aider", "aider"),
            AgentKind("auggie", "Auggie", "auggie", resume = "--continue", packages = listOf("augmentcode/auggie")),
            AgentKind("grok", "Grok", "grok", fullscreen = true, resume = "--continue"),
            AgentKind("junie", "Junie", "junie", fullscreen = true, resume = "--resume", packages = listOf("jetbrains/junie")),
            AgentKind("kiro", "Kiro", "kiro-cli", names = listOf("kiro-cli-chat")),
            AgentKind("vibe", "Mistral Vibe", "vibe"),
            AgentKind("openhands", "OpenHands", "openhands"),
            AgentKind("agy", "Antigravity", "agy"),
            AgentKind("qoder", "Qoder", "qodercli", resume = "--continue", names = listOf("qoder")),
            AgentKind("codebuddy", "CodeBuddy", "codebuddy", resume = "--continue", packages = listOf("codebuddy-code")),
            AgentKind("continue", "Continue", "cn", resume = "--resume"),
            AgentKind("command-code", "Command Code", "command-code", resume = "--continue", packages = listOf("command-code")))

        private val interpreters = Regex("node|nodejs|bun|deno|python[0-9.]*")

        /** Whether [command] runs programs written in a scripting language, as many agents are. */
        fun runs(command: String) = interpreters.matches(command.lowercase())

        /** What Herdr calls the agents that it knows, where that differs. */
        private val herdr = mapOf("cursor" to "cursor-agent", "qodercli" to "qoder")

        /** An agent by Herdr's name for it. Herdr knows some that Shelly doesn't. */
        fun fromHerdr(id: String): AgentKind? = if (!Regex("[a-z][a-z0-9_-]{0,31}").matches(id)) null else
            of(herdr[id] ?: id) ?: AgentKind(id, id.replaceFirstChar { it.uppercaseChar() }, id)

        fun of(id: String, own: List<AgentKind> = emptyList()) = (entries + own).firstOrNull { it.id == id }

        /** What the helper looks for: names of programs, and parts of paths, which start with a slash. */
        fun search(own: List<AgentKind>): List<String> = (entries.flatMap { listOf(it.command) + it.names + it.packages.map { part -> "/$part/" } } +
            own.map { it.program.substringAfterLast('/') }).filter { Regex("[A-Za-z0-9_./+-]+").matches(it) }.distinct()

        /** Reads a process's arguments. An editor that has "claude.md" open is not an agent. */
        fun fromProcess(args: String, own: List<AgentKind> = emptyList()): AgentKind? {
            val words = args.trim().split(' ').filter(String::isNotEmpty)
            val program = words.firstOrNull()?.substringAfterLast('/')?.removePrefix("-") ?: return null
            val all = entries + own
            all.firstOrNull { it.called(program) }?.let { return it }
            // A script may start the agent and stay in front of it.
            if (program in Shells) return words.getOrNull(1)?.takeIf { !it.startsWith("-") }?.let { script -> all.firstOrNull { it.called(script.substringAfterLast('/')) } }
            if (!runs(program)) return null
            // One Hermes in the background serves every terminal. It isn't a session.
            if ("hermes_cli.main" in words) return Hermes.takeIf { "gateway" !in words }
            val script = words.drop(1).firstOrNull { !it.startsWith("-") } ?: return null
            val name = script.substringAfterLast('/')
            return all.firstOrNull { it.called(name) || it.called(name.substringBeforeLast('.')) }
                ?: entries.firstOrNull { kind -> kind.packages.any { "/$it/" in script } }
        }

        /** Someone's own agent. [command] is one line, as they would type it. */
        fun own(id: String, name: String, command: String) = AgentKind(id, name.trim(), command.trim(), custom = true)

        /** Why [name] and [command] can't be saved, or null. */
        fun problem(name: String, command: String): String? = when {
            name.isBlank() || command.isBlank() -> "Enter a name and a command."
            (name + command).any { it.isISOControl() } -> "Use one line for each."
            own("", name, command).program.isEmpty() -> "Enter the program to run too, not only variables."
            else -> null
        }
    }
}

internal data class AgentPane(
    val server: String, val pane: String, val session: String, val tty: String, val dead: Boolean,
    val folder: String, val title: String, val kind: AgentKind?,
    /** The program in front, by tmux's or Herdr's reckoning, and the host's own name. */
    val command: String = "", val machine: String = "",
    /** The program has switched to the terminal's alternate screen. */
    val fullscreen: Boolean = false,
    /** Herdr's own name for the terminal in this pane, and what it says the agent does. Empty in tmux. */
    val terminal: String = "", val status: String = "",
    /** The name someone gave the pane in Herdr. */
    val label: String = "",
) {
    /** Matches the name the helper gives this pane's files. */
    val key get() = server + "." + pane.removePrefix("%")
    val runtime: AgentRuntime get() = if (terminal.isEmpty()) TmuxRuntime else HerdrRuntime
    /** What a terminal tab keeps to show this pane. */
    val mux get() = if (terminal.isEmpty()) session else herdrMux(session, terminal)
    val project get() = folder.trimEnd('/').substringAfterLast('/').ifEmpty { "/" }
}

/** The last thing an agent reported. [payload] is what the agent passed to its hook. */
internal data class AgentReport(val agent: String, val event: String, val key: String, val at: Long, val payload: JSONObject) {
    val transcript get() = payload.optString("transcript_path").takeIf { it.startsWith("/") }
}

/** A question whose hook is waiting for Shelly right now. */
internal data class AgentAsk(val id: String, val key: String, val at: Long, val payload: JSONObject, val agent: String = "")

internal data class HostSnapshot(
    val panes: List<AgentPane> = emptyList(),
    val reports: Map<String, AgentReport> = emptyMap(),
    /** When each pane last started or finished a tool, in epoch seconds. */
    val tools: Map<String, Long> = emptyMap(),
    val asks: List<AgentAsk> = emptyList(),
    /** The host has neither tmux nor Herdr. */
    val tmuxMissing: Boolean = false,
    /** The host's Herdr is too old to tell what runs in it. */
    val herdrOld: Boolean = false,
)

internal enum class AgentState(val label: String) {
    NeedsYou("Needs you"), Working("Working"), Done("Done"), Ready("Ready"), Open("Open"), Ended("Ended"),
}

/** One screenful from `agent.sh watch`. Lines that don't fit the format are ignored. */
internal fun parseSnapshot(lines: List<String>, own: List<AgentKind> = emptyList()): HostSnapshot {
    val agents = mutableMapOf<String, AgentKind>()
    val scripts = mutableSetOf<String>()
    val rows = mutableListOf<List<String>>()
    val reports = mutableMapOf<String, AgentReport>()
    val tools = mutableMapOf<String, Long>()
    val asks = mutableListOf<AgentAsk>()
    val herdr = mutableListOf<Pair<String, String>>()
    /** The terminal and the program in front of panes in which Herdr knows no agent. */
    val fronts = mutableMapOf<String, Pair<String, String>>()
    var missing = false
    var old = false
    for (line in lines) when {
        line == "X" -> missing = true
        line == "Y" -> old = true
        line.startsWith("H//:") -> line.split("//:", limit = 3).takeIf { it.size == 3 }?.let { herdr += it[1] to it[2] }
        line.startsWith("I//:") -> line.split("//:", limit = 5).takeIf { it.size == 5 }?.let { fronts[it[1] + "." + it[2]] = it[3].removePrefix("/dev/") to it[4].removePrefix("-") }
        line.startsWith("P//:") -> line.split("//:", limit = 12).takeIf { it.size == 12 }?.let(rows::add)
        line.startsWith("B ") -> scripts += line.drop(2).trim().removePrefix("/dev/")
        line.startsWith("A ") -> {
            val text = line.drop(2).trim()
            val tty = text.substringBefore(' ')
            AgentKind.fromProcess(text.substringAfter(' ', ""), own)?.let { kind ->
                // A launcher and the agent it starts share a terminal. Keep the first known one.
                if (tty != "?" && tty != "??") agents.putIfAbsent(tty.removePrefix("/dev/"), kind)
            }
        }
        line.startsWith("T\t") -> line.split('\t').takeIf { it.size >= 5 }?.let { tools[it[3]] = it[4].toLongOrNull() ?: 0 }
        line.startsWith("E\t") -> line.split('\t', limit = 6).takeIf { it.size == 6 }?.let { part ->
            val payload = runCatching { JSONObject(part[5]) }.getOrNull() ?: JSONObject()
            reports[part[3]] = AgentReport(part[1], part[2], part[3], part[4].toLongOrNull() ?: 0, payload)
        }
        line.startsWith("Q\t") -> line.split('\t', limit = 7).takeIf { it.size == 7 }?.let { part ->
            runCatching { JSONObject(part[6]) }.getOrNull()?.let { asks += AgentAsk(part[5], part[3], part[4].toLongOrNull() ?: 0, it, part[1]) }
        }
    }
    val panes = rows.map { row ->
        val tty = row[4].removePrefix("/dev/")
        val command = row[6].removePrefix("-")
        // Shelly marks the panes it starts someone's own agent in, because its process may have any name.
        val marked = row[8].takeIf { it.isNotEmpty() && (command !in Shells || tty in scripts) }?.let { AgentKind.of(it, own) }
        AgentPane(row[1], row[2], row[3], row[4], row[5] == "1", row[10], row[11], agents[tty] ?: marked, command, row[7], row[9] == "1")
    } + herdr.flatMap { (session, text) -> herdrPanes(session, text) { pane, mark ->
        val (tty, command) = fronts["$session.$pane"] ?: ("" to "")
        val marked = mark.takeIf { it.isNotEmpty() && command.isNotEmpty() && (command !in Shells || tty in scripts) }?.let { AgentKind.of(it, own) }
        Triple(tty, command, agents[tty] ?: marked)
    } }
    return HostSnapshot(panes, reports, tools, asks.sortedBy { it.at }, missing && herdr.isEmpty() && "W" !in lines, old)
}

internal val Shells = setOf("sh", "bash", "zsh", "fish", "dash", "ash", "ksh", "tcsh", "csh", "nu", "elvish", "pwsh")

/**
 * This pane with the agent known to run in it, [last], when the host lists none but something that could be it is in front.
 * An agent may be installed in a way Shelly doesn't know. Saying that it ended needs proof, such as a shell in front.
 */
internal fun AgentPane.assuming(last: AgentKind?): AgentPane =
    if (kind == null && !dead && last != null && (AgentKind.runs(command) || command == last.program.substringAfterLast('/'))) copy(kind = last) else this

/** Another program, such as an editor, that runs where the agent was. */
internal val AgentPane.other: String? get() = command.takeIf { kind == null && !dead && it.isNotEmpty() && it !in Shells }

/** What this pane's agent asks. A question left by another agent that ran here before doesn't count. */
internal fun HostSnapshot.asks(pane: AgentPane) = if (pane.kind?.chat == false) emptyList() else
    asks.filter { it.key == pane.key && (pane.kind == null || it.agent.isEmpty() || it.agent == pane.kind.id) }

internal fun HostSnapshot.state(pane: AgentPane): AgentState {
    if (pane.kind == null || pane.dead) return AgentState.Ended
    if (asks(pane).isNotEmpty()) return AgentState.NeedsYou
    // What the agent itself reports is more exact. Without that, Herdr can tell from the screen.
    val report = reports[pane.key]?.takeIf { pane.kind.chat && it.agent == pane.kind.id } ?: return when (pane.status) {
        "blocked" -> AgentState.NeedsYou
        "working" -> AgentState.Working
        "done" -> AgentState.Done
        "idle" -> AgentState.Ready
        else -> AgentState.Open
    }
    return when (report.event) {
        // The question may have been answered in the terminal. A later tool says so.
        "PermissionRequest" -> if ((tools[pane.key] ?: 0) > report.at) AgentState.Working else AgentState.NeedsYou
        "UserPromptSubmit", "Answered" -> AgentState.Working
        "Stop" -> AgentState.Done
        "SessionStart", "Stopped" -> AgentState.Ready
        else -> AgentState.Open
    }
}
