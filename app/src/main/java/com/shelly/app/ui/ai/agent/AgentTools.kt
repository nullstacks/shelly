package com.shelly.app.ui.ai.agent

import com.shelly.app.data.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.ai.ReadOutput
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

/** What the agent can reach on one host. Tests replace it. */
internal interface AgentHost {
    val label: String
    val folder: String
    /** Connects if needed and works out the starting folder. */
    suspend fun prepare()
    suspend fun run(command: String, seconds: Int): ResultText
    suspend fun terminal(): String?
    suspend fun read(path: String, limit: Int): FileSample
    suspend fun write(path: String, bytes: ByteArray, expected: FileVersion?): FileVersion?
    suspend fun create(path: String, bytes: ByteArray)
    suspend fun delete(path: String)
    suspend fun record(command: String)
    suspend fun close()
}

internal const val AgentFileLimit = 256 * 1024
private const val CommandOutput = 64 * 1024

/** Commands use their own SSH connection, held for one run. They never touch the terminal the person sees. */
internal class DeviceAgentHost(
    private val hostId: String,
    override val label: String,
    startFolder: String,
    private val endpoint: String?,
    private val reader: () -> ReadOutput?,
) : AgentHost {
    override var folder = startFolder
        private set
    private var home = ""
    private var chain: ConnectionChain? = null
    private val local get() = hostId == LocalLinux.HostId
    private val confirm: ConfirmHost = ServiceLocator.hostTrust::confirm

    private fun checkHost() {
        val current = checkNotNull(device.host(hostId)) { "This host has been removed." }
        check(endpoint == null || current.endpoint == endpoint) { "The saved connection changed. Start a new chat." }
    }

    override suspend fun prepare() {
        checkHost()
        if (home.isEmpty()) {
            home = shell("printf %s \"\$HOME\"", 20).output.lines().last().trim().takeIf { it.startsWith("/") } ?: "/"
            if (!folder.startsWith("/")) folder = home
        }
    }

    private suspend fun shell(script: String, seconds: Int): ResultText {
        checkHost()
        if (local) return LocalLinux.run(script, seconds, CommandOutput)
        val open = chain?.takeIf { link -> link.sessions.all { it.isConnected } } ?: run {
            close()
            device.ssh.connect(hostId, confirm, endpoint).also { chain = it }
        }
        // The account may use fish or csh, so ask for a POSIX shell. Nothing can wait for keyboard input.
        return open.execute("/bin/sh -c " + quote(script) + " </dev/null", seconds, CommandOutput)
    }

    override suspend fun run(command: String, seconds: Int): ResultText {
        val mark = "shelly-" + UUID.randomUUID()
        val result = shell(
            """
            |trap 'printf "\n%s%s\n" $mark "${'$'}PWD"' EXIT
            |export PAGER=cat GIT_PAGER=cat SYSTEMD_PAGER=cat GIT_TERMINAL_PROMPT=0 DEBIAN_FRONTEND=noninteractive
            |cd -- ${quote(folder)} || exit 1
            |
            """.trimMargin() + command + "\n", seconds,
        )
        val note = Regex("\\n?" + mark + "(/[^\\n]*)\\n?").find(result.output)
        note?.let { folder = it.groupValues[1] }
        return result.copy(output = (if (note == null) result.output else result.output.removeRange(note.range)).trim('\n'))
    }

    override suspend fun terminal(): String? {
        val read = reader() ?: return null
        return withTimeoutOrNull(3_000) {
            suspendCancellableCoroutine { waiting ->
                read(false) { text -> if (waiting.isActive) waiting.resume(text) }
            }
        }
    }

    override suspend fun read(path: String, limit: Int): FileSample {
        checkHost()
        return device.readSample(hostId, path, limit, confirm)
    }

    override suspend fun write(path: String, bytes: ByteArray, expected: FileVersion?): FileVersion? {
        checkHost()
        return device.writeFile(hostId, path.substringBeforeLast('/').ifEmpty { "/" }, path, bytes, expected, confirm).version
    }

    override suspend fun create(path: String, bytes: ByteArray) {
        checkHost()
        device.upload(hostId, path.substringBeforeLast('/').ifEmpty { "/" }, path, { bytes.inputStream() }, confirm, TransferProgress.None)
    }

    override suspend fun delete(path: String) {
        checkHost()
        device.delete(hostId, path.substringBeforeLast('/').ifEmpty { "/" }, path, confirm)
    }

    override suspend fun record(command: String) = device.recordCommand(hostId, command, CommandSource.AI)

    override suspend fun close() {
        val open = chain ?: return
        chain = null
        withContext(NonCancellable + Dispatchers.IO) { open.close() }
    }
}

private fun tool(name: String, description: String, required: List<String>, vararg fields: Pair<String, JSONObject>) =
    JSONObject().put("type", "function").put("function", JSONObject().put("name", name).put("description", description)
        .put("parameters", JSONObject().put("type", "object")
            .put("properties", JSONObject().apply { fields.forEach { (key, value) -> put(key, value) } })
            .put("required", JSONArray(required)).put("additionalProperties", false)))

private fun field(type: String, description: String) = JSONObject().put("type", type).put("description", description)

internal val agentTools: JSONArray get() = JSONArray(listOf(
    tool("run_command", "Run a POSIX shell command on the host without a terminal. Returns its output and exit code. " +
        "The working folder carries over between calls. Keyboard input is not possible, so use non-interactive flags.",
        listOf("command"), "command" to field("string", "The command to run"),
        "timeout_seconds" to field("integer", "Time limit from 1 to 600. The default is 60.")),
    tool("read_terminal", "Read the text now visible in the user's open terminal.", emptyList()),
    tool("read_file", "Read a text file up to 256 KB, with line numbers.", listOf("path"),
        "path" to field("string", "Absolute path, or relative to the working folder"),
        "start_line" to field("integer", "First line, from 1"), "line_count" to field("integer", "How many lines. The default is 300.")),
    tool("search", "Find files by text or by name. Likely secret files are skipped.", listOf("query", "path"),
        "query" to field("string", "Exact text to find, or part of a file name"), "path" to field("string", "Folder to search"),
        "in" to field("string", "What to match: text or name").put("enum", JSONArray(listOf("text", "name")))),
    tool("edit_file", "Replace one exact piece of text in a file. It must occur exactly once, so include enough nearby lines. " +
        "Leave out the line numbers that read_file adds.", listOf("path", "old_text", "new_text"),
        "path" to field("string", "File to edit"), "old_text" to field("string", "Text to replace, copied exactly"),
        "new_text" to field("string", "Replacement text")),
    tool("write_file", "Create a file, or replace a whole file that you have already read.", listOf("path", "content"),
        "path" to field("string", "File to write"), "content" to field("string", "Full contents")),
))

internal fun searchCommand(query: String, path: String, names: Boolean): String {
    val skip = "\\( -name .git -o -name node_modules -o -name proc -o -name sys -o -name .ssh -o -name .gnupg -o -name .aws \\) -prune -o"
    if (names) return "find ${quote(path)} $skip -iname ${quote("*" + query.replace(Regex("[\\\\*?\\[\\]]")) { "\\" + it.value } + "*")} -print 2>/dev/null | head -n 100"
    val secrets = listOf(".env*", "*.pem", "*.key", "id_*", ".netrc", ".pgpass", "shadow*", "gshadow*", ".git-credentials", "*credentials*", "*secret*")
        .joinToString(" ") { "! -name " + quote(it) }
    return "find ${quote(path)} $skip -type f -size -2048 $secrets -exec grep -nIF -e ${quote(query)} /dev/null {} + 2>/dev/null | cut -c 1-400 | head -n 100"
}

internal data class DiffLine(val kind: Char, val text: String)
internal data class FileDiff(val lines: List<DiffLine>, val added: Int, val removed: Int)

/** A line diff with two lines of context. Very large changes are shown as one replaced block. */
internal fun fileDiff(before: String, after: String): FileDiff {
    val old = if (before.isEmpty()) emptyList() else before.removeSuffix("\n").split("\n")
    val new = if (after.isEmpty()) emptyList() else after.removeSuffix("\n").split("\n")
    var start = 0
    while (start < old.size && start < new.size && old[start] == new[start]) start++
    var end = 0
    while (end < old.size - start && end < new.size - start && old[old.size - 1 - end] == new[new.size - 1 - end]) end++
    val a = old.subList(start, old.size - end)
    val b = new.subList(start, new.size - end)
    val middle = mutableListOf<DiffLine>()
    if (a.size.toLong() * b.size <= 1_000_000) {
        val common = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed())
            common[i][j] = if (a[i] == b[j]) common[i + 1][j + 1] + 1 else maxOf(common[i + 1][j], common[i][j + 1])
        var i = 0
        var j = 0
        while (i < a.size || j < b.size) when {
            i < a.size && j < b.size && a[i] == b[j] -> { middle += DiffLine(' ', a[i]); i++; j++ }
            i < a.size && (j == b.size || common[i + 1][j] >= common[i][j + 1]) -> middle += DiffLine('-', a[i++])
            else -> middle += DiffLine('+', b[j++])
        }
    } else {
        a.forEach { middle += DiffLine('-', it) }
        b.forEach { middle += DiffLine('+', it) }
    }
    val lines = old.subList(maxOf(0, start - 2), start).map { DiffLine(' ', it) } + middle +
        old.subList(old.size - end, minOf(old.size, old.size - end + 2)).map { DiffLine(' ', it) }
    // Leave out long unchanged stretches between two edits.
    val near = BooleanArray(lines.size)
    lines.forEachIndexed { index, line ->
        if (line.kind != ' ') for (k in maxOf(0, index - 2)..minOf(lines.lastIndex, index + 2)) near[k] = true
    }
    val shown = mutableListOf<DiffLine>()
    lines.forEachIndexed { index, line ->
        if (near[index]) shown += line
        else if (index > 0 && near[index - 1] && near.drop(index).any { it }) shown += DiffLine('…', "…")
    }
    return FileDiff(shown, middle.count { it.kind == '+' }, middle.count { it.kind == '-' })
}

/** Resolves `.` and `..` so rules see the path that will really be opened. */
internal fun resolvePath(folder: String, path: String): String {
    val parts = ArrayDeque<String>()
    for (part in (if (path.startsWith("/")) path else "$folder/$path").split("/")) when (part) {
        "", "." -> Unit
        ".." -> parts.removeLastOrNull()
        else -> parts.addLast(part)
    }
    return "/" + parts.joinToString("/")
}
