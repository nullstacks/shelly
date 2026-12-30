package com.shelly.app.data.agents

import com.shelly.app.data.*
import org.json.JSONArray
import org.json.JSONObject

/** Adds Shelly's hooks to an agent's settings, or takes them out. Everything else in the file is kept. */
internal object AgentHelper {
    const val Script = ".shelly/agent.sh"
    private val claudeEvents = listOf("SessionStart", "UserPromptSubmit", "PermissionRequest", "PostToolUse", "Stop", "SessionEnd")
    private val codexEvents = listOf("SessionStart", "UserPromptSubmit", "PermissionRequest", "PostToolUse", "Stop")

    fun settingsFile(kind: AgentKind) = if (kind == AgentKind.Codex) ".codex/hooks.json" else ".claude/settings.json"
    private fun events(kind: AgentKind) = if (kind == AgentKind.Codex) codexEvents else claudeEvents

    // The helper has no deadline. Both CLIs impose their own command timeout, in seconds.
    private const val HookSeconds = 7 * 24 * 60 * 60
    private fun handler(kind: AgentKind, event: String) = JSONObject().put("type", "command")
        .put("command", "sh \"\$HOME/$Script\" hook ${kind.id} $event" + if (event == "PermissionRequest") " persistent" else "")
        .put("timeout", if (event == "PermissionRequest") HookSeconds else 10)
        .apply { if (kind == AgentKind.Codex && event == "PermissionRequest") put("statusMessage", "Waiting for an answer from Shelly") }

    private fun ours(value: Any?) = value is JSONObject && Script in value.optString("command")

    fun persistent(text: String): Boolean = JSONObject(text).optJSONObject("hooks")
        ?.optJSONArray("PermissionRequest").items().any { group ->
            (group as? JSONObject)?.optJSONArray("hooks").items().any {
                it is JSONObject && ours(it) && it.optString("command").endsWith(" PermissionRequest persistent") &&
                    it.optLong("timeout") >= HookSeconds
            }
        }

    fun installed(kind: AgentKind, text: String?): Boolean {
        val hooks = text?.let { runCatching { JSONObject(it) }.getOrNull() }?.optJSONObject("hooks") ?: return false
        return events(kind).all { event -> hooks.optJSONArray(event).items().any { group ->
            (group as? JSONObject)?.optJSONArray("hooks").items().any(::ours)
        } }
    }

    /** Returns the new file text. Throws when the file can't be changed without losing something. */
    fun merge(kind: AgentKind, text: String?): String {
        val root = parse(text)
        strip(root)
        val hooks = root.opt("hooks") ?: JSONObject().also { root.put("hooks", it) }
        require(hooks is JSONObject) { Unreadable }
        for (event in events(kind)) {
            val groups = hooks.opt(event) ?: JSONArray().also { hooks.put(event, it) }
            require(groups is JSONArray) { Unreadable }
            groups.put(JSONObject().put("hooks", JSONArray().put(handler(kind, event))))
        }
        return write(root, indent(text))
    }

    fun remove(text: String): String {
        val root = parse(text)
        strip(root)
        return write(root, indent(text))
    }

    private const val Unreadable = "This settings file has a layout Shelly doesn't know, so it was left alone."

    private fun strip(root: JSONObject) {
        val hooks = root.optJSONObject("hooks") ?: return
        var changed = false
        for (event in hooks.keys().asSequence().toList()) {
            val groups = hooks.optJSONArray(event) ?: continue
            if (groups.items().none { (it as? JSONObject)?.optJSONArray("hooks").items().any(::ours) }) continue
            changed = true
            val kept = JSONArray()
            for (group in groups.items()) {
                val list = (group as? JSONObject)?.optJSONArray("hooks")
                if (list == null || list.items().none(::ours)) { kept.put(group); continue }
                val others = list.items().filterNot(::ours)
                if (others.isNotEmpty()) kept.put(group.put("hooks", JSONArray(others)))
            }
            if (kept.length() == 0) hooks.remove(event) else hooks.put(event, kept)
        }
        if (changed && hooks.length() == 0) root.remove("hooks")
    }

    private fun parse(text: String?): JSONObject {
        if (text.isNullOrBlank()) return JSONObject()
        // Android's parser accepts comments and stray commas, and would silently drop them.
        require(strictJson(text)) { "This settings file has comments or a mistake in it, so Shelly left it alone." }
        return JSONObject(text)
    }

    internal fun strictJson(text: String): Boolean {
        var inside = false
        var previous = ' '
        var i = 0
        while (i < text.length) {
            val c = text[i++]
            if (inside) {
                if (c == '\\') i++ else if (c == '"') { inside = false; previous = '"' }
                continue
            }
            when {
                c == '"' -> inside = true
                c.isWhitespace() -> Unit
                c in "}]" -> { if (previous == ',') return false; previous = c }
                c in "{[:,+-.0123456789abcdefghijklmnopqrstuvwxyzE" -> previous = c
                else -> return false
            }
        }
        return !inside && runCatching { JSONObject(text) }.isSuccess
    }

    private fun indent(text: String?) = Regex("\\n([ \\t]+)\\S").find(text.orEmpty())?.groupValues?.get(1) ?: "  "

    /** Android's own writer escapes every slash, which would touch lines Shelly has no business changing. */
    internal fun write(value: Any?, indent: String): String {
        fun text(value: Any?, pad: String): String = when (value) {
            is JSONObject -> if (value.length() == 0) "{}" else value.keys().asSequence().joinToString(",\n", "{\n", "\n$pad}") {
                "$pad$indent${string(it)}: ${text(value.opt(it), pad + indent)}"
            }
            is JSONArray -> if (value.length() == 0) "[]" else value.items().joinToString(",\n", "[\n", "\n$pad]") { "$pad$indent${text(it, pad + indent)}" }
            is String -> string(value)
            null -> "null"
            is Number -> JSONObject.numberToString(value)
            else -> value.toString()
        }
        return text(value, "") + "\n"
    }

    private fun string(value: String) = buildString {
        append('"')
        for (c in value) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
        append('"')
    }

    private fun JSONArray?.items(): List<Any?> = if (this == null) emptyList() else (0 until length()).map(::opt)
}

/** One file as it will be. [before] is null when it doesn't exist yet, [after] when it will be removed. */
internal class FileChange(val path: String, val before: String?, val after: String?, val version: FileVersion? = null)

/** What will change, shown before anything is saved. [settings] are lines an agent's own command will change. */
internal class HookProposal(val kind: AgentKind, val remove: Boolean, val files: List<FileChange>, val settings: Pair<String, List<CodeLine>>? = null,
    internal val commands: List<String> = emptyList(), internal val stamp: String = "")

/** Shelly's plugin for an agent that has plugins: the files, from the app's assets to a folder on the host. */
internal object AgentPlugin {
    fun folder(kind: AgentKind) = when (kind) {
        AgentKind.Pi -> "\"\${PI_CODING_AGENT_DIR:-\$HOME/.pi/agent}/extensions\""
        else -> "\"\${OPENCODE_CONFIG_DIR:-\${XDG_CONFIG_HOME:-\$HOME/.config}/opencode}/plugins\""
    }

    fun files(kind: AgentKind): Map<String, String> = when (kind) {
        AgentKind.Pi -> mapOf("shelly/index.js" to "pi/index.js", "shelly/bridge.js" to "bridge.js")
        // The one outside the folder is for OpenCode 1, the others are for both.
        AgentKind.OpenCode -> mapOf("shelly.js" to "opencode/shelly.js", "shelly/index.js" to "opencode/shelly/index.js", "shelly/tui.js" to "opencode/shelly/tui.js",
            "shelly/convert.js" to "opencode/shelly/convert.js", "shelly/bridge.js" to "bridge.js")
        else -> emptyMap()
    }

    /** The checksum that the host's `cksum` prints, so a file Shelly saved can be told from one someone changed. */
    fun checksum(bytes: ByteArray): String {
        var sum = 0
        fun add(byte: Int) {
            sum = sum xor (byte shl 24)
            repeat(8) { sum = if (sum < 0) (sum shl 1) xor 0x04C11DB7 else sum shl 1 }
        }
        for (byte in bytes) add(byte.toInt() and 0xff)
        var length = bytes.size
        while (length > 0) { add(length and 0xff); length = length ushr 8 }
        return "${sum.inv().toUInt()} ${bytes.size}"
    }
}

internal class HelperInstaller(private val hostId: String, private val link: AgentLink, private val script: String, private val asset: (String) -> String) {
    private val confirm: ConfirmHost = com.shelly.app.di.ServiceLocator.hostTrust::confirm

    private suspend fun home() = link.run("printf %s \"\$HOME\"", 20).output.lines().last().trim()
        .also { check(it.startsWith("/")) { "Couldn’t find the home folder on this host." } }

    private suspend fun load(path: String): FileSample? {
        if (link.run("test -e ${quote(path)}", 20).exit != 0) return null
        return device.readSample(hostId, path, 1_000_000, confirm).also { check(!it.truncated) { "The settings file is too large to change safely." } }
    }

    /** A plugin's files on this host: full path, contents in this app, and the checksum there. Null means there is no such file. */
    private class Installed(val path: String, val content: String, val sum: String?, val known: String?) {
        val current get() = sum == AgentPlugin.checksum(content.toByteArray())
        /** Saved by Shelly and not changed since. */
        val ours get() = sum == null || current || sum == known
    }

    private suspend fun plugin(kind: AgentKind): List<Installed> {
        val files = AgentPlugin.files(kind)
        val out = link.run("d=${AgentPlugin.folder(kind)}; printf 'D %s\\n' \"\$d\"; for f in ${files.keys.joinToString(" ", transform = ::quote)}; do " +
            "[ -e \"\$d/\$f\" ] && printf 'F %s %s\\n' \"\$(cksum < \"\$d/\$f\" | tr -s ' \\t' ' ')\" \"\$f\"; done; sed 's/^/S /' \"\$HOME/$Saved\" 2>/dev/null; true", 20).output.lines()
        val folder = checkNotNull(out.firstOrNull { it.startsWith("D /") }) { "Couldn’t find the plugin folder on this host." }.drop(2)
        val there = out.filter { it.startsWith("F ") }.associate { line -> line.drop(2).trim().split(' ', limit = 3).let { it[2] to "${it[0]} ${it[1]}" } }
        val saved = out.filter { it.startsWith("S ") }.mapNotNull { line -> line.drop(2).split(' ', limit = 4).takeIf { it.size == 4 }?.let { it[3] to "${it[1]} ${it[2]}" } }.toMap()
        return files.map { (name, source) -> Installed("$folder/$name", asset(source), there[name], saved["$folder/$name"]) }
    }

    /** Chat for Hermes was part of an earlier Shelly. All that is left of it here is how to take it out of a host. */
    private val hermes = HermesRemoval(link)

    suspend fun installed(kind: AgentKind, needsUpdate: () -> Unit = {}): Boolean {
        if (kind == AgentKind.Hermes) return hermes.installed()
        val probe = link.run("test -f \"\$HOME/${AgentHelper.Script}\" && printf %s \"\$HOME\"", 20)
        if (probe.exit != 0) return false
        val home = probe.output.lines().last().trim()
        check(home.startsWith("/")) { "Couldn’t find the home folder on this host." }
        val target = "$home/${AgentHelper.Script}"
        if (kind.plugin) {
            val files = plugin(kind)
            if (files.any { it.sum == null }) return false
            // From an older Shelly. Files someone changed stay as they are.
            if (files.any { !it.current && it.ours }) saveFiles(kind, files.filter { it.ours }.map { it.path to it.content })
        } else {
            val text = load("$home/${AgentHelper.settingsFile(kind)}")?.bytes?.decodeToString() ?: return false
            if (!AgentHelper.installed(kind, text)) return false
            if (!AgentHelper.persistent(text)) needsUpdate()
        }
        // Turned on by an older Shelly: keep its script in step with this app. If that fails, the old one still works.
        link.run("printf %s ${quote(script)} | cmp -s - ${quote(target)} || { ${save(home)}; }", 20)
        return true
    }

    suspend fun propose(kind: AgentKind, remove: Boolean = false): HookProposal {
        if (kind == AgentKind.Hermes) return hermes.propose()
        if (!kind.plugin) {
            val path = home() + "/" + AgentHelper.settingsFile(kind)
            val file = load(path)
            val before = file?.bytes?.decodeToString()
            return HookProposal(kind, remove, listOf(FileChange(path, before, if (remove) AgentHelper.remove(before.orEmpty()) else AgentHelper.merge(kind, before), file?.version)))
        }
        val files = plugin(kind)
        files.firstOrNull { !it.ours }?.let { error("${it.path} isn’t the file Shelly saves there, so it was left alone. Move or rename it, then try again.") }
        val changes = if (remove) files.filter { it.sum != null }.map { FileChange(it.path, it.content, null) }
            else files.map { FileChange(it.path, if (it.sum == null) null else if (it.current) it.content else "", it.content) }
        return HookProposal(kind, remove, changes)
    }

    private fun save(home: String): String {
        val target = "$home/${AgentHelper.Script}"
        return "umask 077; mkdir -p ${quote("$home/.shelly")} && printf %s ${quote(script)} > ${quote("$target.new")} && mv -f ${quote("$target.new")} ${quote(target)}"
    }

    private suspend fun saveFiles(kind: AgentKind, files: List<Pair<String, String>>) {
        for ((path, content) in files) {
            val saved = link.run("mkdir -p ${quote(path.substringBeforeLast('/'))} && printf %s ${quote(content)} > ${quote("$path.new")} && mv -f ${quote("$path.new")} ${quote(path)}", 30)
            check(saved.exit == 0) { "Couldn’t save $path." }
        }
        val lines = files.joinToString("") { (path, content) -> "${kind.id} ${AgentPlugin.checksum(content.toByteArray())} $path\n" }
        remember(files.map { it.first }, lines)
    }

    /** Keeps a list of what Shelly saved. Lines for [paths] are replaced with [lines]. */
    private suspend fun remember(paths: List<String>, lines: String) {
        val drop = paths.joinToString("") { " -e ${quote(" $it")}" }
        link.run("umask 077; f=\"\$HOME/$Saved\"; mkdir -p \"\$HOME/.shelly\"; touch \"\$f\"; { grep -vF$drop \"\$f\"; printf %s ${quote(lines)}; } > \"\$f.new\"; mv -f \"\$f.new\" \"\$f\"", 20)
    }

    suspend fun apply(proposal: HookProposal) {
        if (proposal.kind == AgentKind.Hermes) return hermes.apply(proposal)
        val home = home()
        val remove = proposal.remove
        if (!remove) check(link.run(save(home), 20).exit == 0) { "Couldn’t save the helper in ~/.shelly." }
        if (!proposal.kind.plugin) return settings(proposal.files.single(), remove)
        if (!remove) saveFiles(proposal.kind, proposal.files.map { it.path to it.after!! })
        if (remove && proposal.files.isNotEmpty()) {
            val paths = proposal.files.map { it.path }
            val folder = paths.first { "/shelly/" in it }.substringBeforeLast('/')
            val gone = link.run("rm -f -- ${paths.joinToString(" ", transform = ::quote)}; rmdir ${quote(folder)} 2>/dev/null;" +
                " rm -f -- \"\$HOME/.shelly/run/chat/${proposal.kind.id}\"-*; [ ! -e ${quote(paths.first())} ]", 20)
            check(gone.exit == 0) { "Couldn’t remove the files." }
            remember(paths, "")
        }
    }

    private suspend fun settings(change: FileChange, remove: Boolean) {
        val after = checkNotNull(change.after)
        val folder = change.path.substringBeforeLast('/')
        if (change.before == null) {
            if (remove) return
            check(link.run("mkdir -p ${quote(folder)}", 20).exit == 0) { "Couldn’t create $folder." }
            device.upload(hostId, folder, change.path, { after.byteInputStream() }, confirm)
        } else if (change.before != after) {
            check(link.run("cp -p ${quote(change.path)} ${quote(change.path + ".before-shelly")}", 20).exit == 0) { "Couldn’t make a backup, so nothing was changed." }
            device.writeFile(hostId, folder, change.path, after.toByteArray(), change.version, confirm)
        }
    }

    /** Only once no agent uses it. */
    suspend fun removeScript() { link.run("rm -rf -- \"\$HOME/.shelly/agent.sh\" \"\$HOME/.shelly/run\" \"\$HOME/$Saved\"; rmdir \"\$HOME/.shelly\" 2>/dev/null; true", 20) }
}

/** The list of files that Shelly saved on a host, with their checksums. */
private const val Saved = ".shelly/installed"

/** Takes the chat that Shelly 0.30.0 could add to Hermes out again, and gives Hermes its earlier settings back. */
private class HermesRemoval(private val link: AgentLink) {
    private val home = "\"\${HERMES_HOME:-\$HOME/.hermes}\""

    suspend fun installed() = link.run("[ -f $home/plugins/shelly/plugin.yaml ] && grep -q '^hermes ' \"\$HOME/$Saved\"", 20).exit == 0

    /** Hermes changes its own settings, because only it can do that without disturbing comments. */
    suspend fun propose(): HookProposal {
        val names = listOf("plugins.enabled", "security.approval.transport", "security.approval.transport_fallback")
        // Hermes can take many seconds to start on a small server, so ask it only about sections the file has.
        val out = slow("command -v hermes >/dev/null || exit 90; d=$home; c=\"\$d/config.yaml\"; printf 'C %s\\n' \"\$c\"; printf 'S %s\\n' \"\$($Stamp)\"; t=\$(mktemp -d); " +
            "for f in plugin.yaml __init__.py; do p=\"\$d/plugins/shelly/\$f\"; [ ! -f \"\$p\" ] || printf 'F %s %s\\n' \"\$(cksum < \"\$p\" | tr -s ' \\t' ' ')\" \"\$p\"; done; sed -n 's/^hermes /K /p' \"\$HOME/$Saved\"; " +
            "has() { [ -f \"\$c\" ] && grep -Eq \"^['\\\"]?\$1['\\\"]? *:|^ *\\{\" \"\$c\"; }; " +
            names.indices.joinToString("") { "{ has ${names[it].substringBefore('.')} && { hermes config get ${names[it]} > \"\$t/$it\" 2> \"\$t/$it.why\" || grep -Eqi 'not (set|found)' \"\$t/$it.why\" || touch \"\$t/failed\"; }; } & " } +
            // Without the list of plugins, taking one out would remove the others.
            "wait; [ ! -e \"\$t/failed\" ] || { rm -rf \"\$t\"; exit 92; }; " + names.indices.joinToString("") { "[ ! -f \"\$t/$it\" ] || sed 's/^/$it /' \"\$t/$it\"; echo; " } +
            "rm -rf \"\$t\"; grep -Eo '^ *transport_fallback: ' \"\$c\" 2>/dev/null | sed 's/^/H /'; grep '^hermes-was ' \"\$HOME/$Saved\" 2>/dev/null; true")
        check(out.exit != 90) { "Couldn’t find the hermes command on this host." }
        check(out.exit != 92) { "Hermes couldn’t read its settings. Run “hermes doctor” on the host, then try again." }
        val lines = out.output.lines()
        fun value(index: Int) = lines.filter { it.startsWith("$index ") }.joinToString("\n") { it.drop(2) }
        val config = checkNotNull(lines.firstOrNull { it.startsWith("C /") }) { "Couldn’t find Hermes’ settings." }.drop(2)
        val known = lines.filter { it.startsWith("K ") }.map { it.drop(2) }
        val files = lines.filter { it.startsWith("F ") }.map { it.drop(2) }
        files.firstOrNull { it !in known }?.let { error("${it.split(' ', limit = 3).last()} isn’t the file Shelly saved, so it was left alone. Move or rename it, then try again.") }
        val enabled = listed(value(0))
        val was = lines.firstOrNull { it.startsWith("hermes-was ") }?.split(' ')?.drop(1).orEmpty()
        val commands = mutableListOf<String>()
        val preview = mutableListOf<CodeLine>()
        fun set(name: String, value: String?, before: String, after: String = value.orEmpty()) {
            commands += if (value == null) "hermes config unset $name" else "hermes config set $name ${quote(value)}"
            if (before.isNotEmpty()) preview += CodeLine('-', "$name: $before", null, null)
            if (value != null) preview += CodeLine('+', "$name: $after", null, null)
        }
        if ("shelly" in enabled) (enabled - "shelly").let { rest ->
            set(names[0], rest.takeIf { it.isNotEmpty() }?.let { JSONArray(it).toString().replace("\\/", "/") }, enabled.joinToString(", "), rest.joinToString(", "))
        }
        if (value(1).trim() == "shelly") {
            set(names[1], was.getOrNull(0)?.takeIf { it != "-" }, "shelly")
            set(names[2], was.getOrNull(1)?.takeIf { it != "-" }, if (lines.any { it.startsWith("H ") }) value(2).trim() else "")
        }
        return HookProposal(AgentKind.Hermes, true, files.map { FileChange(it.split(' ', limit = 3).last(), "", null) }, (config to preview).takeIf { commands.isNotEmpty() },
            commands, checkNotNull(lines.firstOrNull { it.startsWith("S ") }).drop(2))
    }

    suspend fun apply(proposal: HookProposal) {
        if (proposal.commands.isNotEmpty()) {
            val done = slow("c=${quote(proposal.settings!!.first)}; [ \"\$($Stamp)\" = ${quote(proposal.stamp)} ] || exit 91; b=\"\$c.before-shelly\"; cp -p \"\$c\" \"\$b\" || exit 90; " +
                "{ ${proposal.commands.joinToString(" && ")}; } >/dev/null 2>&1 || { cat \"\$b\" > \"\$c\"; exit 92; }", 300)
            check(done.exit != 91) { "Hermes’ settings changed meanwhile, so nothing was done. Go back and try again." }
            check(done.exit != 90) { "Couldn’t make a backup, so Hermes’ settings weren’t changed." }
            check(done.exit == 0) { "Hermes couldn’t change its settings, so Shelly put them back. Run “hermes doctor” on the host, then try again." }
        }
        // Python leaves its compiled copy next to the plugin.
        val gone = link.run("d=$home/plugins/shelly; rm -f -- \"\$d/plugin.yaml\" \"\$d/__init__.py\" \"\$d\"/__pycache__/__init__.*.pyc; rmdir \"\$d/__pycache__\" \"\$d\" 2>/dev/null; " +
            "rm -f -- \"\$HOME/.shelly/run/chat/hermes\"-*; f=\"\$HOME/$Saved\"; umask 077; { grep -v -e '^hermes ' -e '^hermes-was ' \"\$f\"; true; } > \"\$f.new\"; mv -f \"\$f.new\" \"\$f\"; [ ! -e \"\$d/plugin.yaml\" ]", 20)
        check(gone.exit == 0) { "Couldn’t remove the files." }
    }

    private suspend fun slow(command: String, seconds: Int = 180): ResultText = try { link.run(command, seconds) } catch (_: HostSlow) { error("Hermes took too long to answer. Try again.") }

    private companion object {
        /** Tells whether the settings file in $c changed. */
        const val Stamp = "{ cksum < \"\$c\"; } 2>/dev/null | tr -s ' \\t' ' '"

        fun listed(output: String) = output.lines().mapNotNull { Regex("^\\s*- +(.+?)\\s*$").find(it)?.groupValues?.get(1)?.trim('\'', '"') }
    }
}
