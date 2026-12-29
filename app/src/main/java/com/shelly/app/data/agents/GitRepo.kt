package com.shelly.app.data.agents

import com.shelly.app.data.ResultText
import com.shelly.app.data.quote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [kind] is '+', '-', ' ' for context, or '…' for a gap. */
internal data class CodeLine(val kind: Char, val text: String, val old: Int?, val new: Int?)

internal enum class ChangeArea(val label: String) { Staged("Staged"), Unstaged("Unstaged"), Untracked("Untracked") }

internal data class ChangedFile(
    val path: String, val area: ChangeArea, val status: Char, val from: String? = null,
    val added: Int = 0, val removed: Int = 0, val binary: Boolean = false,
) {
    val key get() = area.name + ":" + path
}

internal data class GitStatus(
    val root: String, val branch: String, val upstream: String?, val ahead: Int, val behind: Int, val files: List<ChangedFile>,
) {
    val added get() = files.sumOf { it.added }
    val removed get() = files.sumOf { it.removed }
}

internal data class Commit(val id: String, val author: String, val at: Long, val subject: String)
internal data class FileChanges(val lines: List<CodeLine>, val binary: Boolean = false, val cut: Boolean = false)

private const val DiffBytes = 1_000_000

/** Git on the host. Every path comes from git itself and is quoted; none is treated as a pattern. */
internal class GitRepo(private val folder: String, private val run: suspend (String, Int) -> ResultText) {
    private fun git(root: String, args: String) =
        "GIT_TERMINAL_PROMPT=0 GIT_OPTIONAL_LOCKS=0 git -C ${quote(root)} --no-pager --literal-pathspecs -c core.quotepath=false $args"

    /** Null when the folder is not in a repository. */
    suspend fun status(): GitStatus? {
        val mark = "\\n==shelly==\\n"
        // Resolve the root in the same exec channel as status. Keep its path out of shell code.
        val locate = "top=\$(git -C ${quote(folder)} rev-parse --show-toplevel 2>/dev/null) || exit 1; " +
            "cd \"\$top\" || exit 1; printf '%s\\0' \"\$top\"; "
        val result = run(locate + listOf(
            git(".", "status --porcelain=v2 --branch -z --untracked-files=all"),
            git(".", "diff --numstat -z --no-ext-diff"),
            git(".", "diff --cached --numstat -z --no-ext-diff"),
        ).joinToString("; printf '$mark'; ") { "$it 2>/dev/null | head -c 300000" }, 40)
        if (result.exit != 0) return null
        val top = result.output.substringBefore('\u0000', "").takeIf { it.startsWith("/") } ?: return null
        return withContext(Dispatchers.Default) {
            val parts = result.output.substringAfter('\u0000').split("\n==shelly==\n")
            parseStatus(top, parts[0], parseNumstat(parts.getOrElse(1) { "" }), parseNumstat(parts.getOrElse(2) { "" }))
        }
    }

    suspend fun changes(root: String, file: ChangedFile, context: Int = 3): FileChanges {
        if (file.binary) return FileChanges(emptyList(), binary = true)
        val paths = listOfNotNull(file.from, file.path).joinToString(" ") { quote(it) }
        val command = when (file.area) {
            // Comparing with nothing shows a new file as added lines, and exits 1 because they differ.
            ChangeArea.Untracked -> "cd ${quote(root)} && " + git(root, "diff --no-index --no-color --no-ext-diff --no-textconv -- /dev/null ${quote(file.path)}")
            ChangeArea.Staged -> git(root, "diff --cached -M --no-color --no-ext-diff --no-textconv -U$context -- $paths")
            ChangeArea.Unstaged -> git(root, "diff --no-color --no-ext-diff --no-textconv -U$context -- $paths")
        }
        return read(command)
    }

    suspend fun commitFiles(root: String, commit: String): List<ChangedFile> {
        fun show(what: String) = git(root, "show --format= $what -z --no-renames --no-ext-diff ${commitId(commit)}") + " 2>/dev/null | head -c 300000"
        val parts = run(show("--numstat") + "; printf '\\n==shelly==\\n'; " + show("--name-status"), 30).output.split("\n==shelly==\n")
        // Pairs of a letter and a path.
        val letters = parts.getOrElse(1) { "" }.trimStart('\n').split('\u0000').chunked(2).filter { it.size == 2 }.associate { (letter, path) -> path to letter }
        return parseNumstat(parts[0]).map { (path, count) ->
            ChangedFile(path, ChangeArea.Staged, letters[path]?.firstOrNull() ?: 'M', added = count.first, removed = count.second, binary = count.third)
        }
    }

    suspend fun commitChanges(root: String, commit: String, path: String): FileChanges =
        read(git(root, "show --format= --no-renames --no-color --no-ext-diff --no-textconv ${commitId(commit)} -- ${quote(path)}"))

    private suspend fun read(command: String): FileChanges {
        val output = run("{ $command; } 2>/dev/null | head -c ${DiffBytes + 1}", 40).output
        val cut = output.toByteArray().size > DiffBytes
        return parseDiff(output).copy(cut = cut)
    }

    /** [branch] is shown without switching to it. */
    suspend fun log(root: String, branch: String? = null, count: Int = 60): List<Commit> =
        run(git(root, "log -n $count --format='%H%x1f%an%x1f%at%x1f%s%x1e'" + (branch?.let { " ${quote("refs/heads/$it")} --" } ?: "")) + " 2>/dev/null", 30).output.split('\u001e').mapNotNull { row ->
            val part = row.trim('\n').split('\u001f')
            if (part.size < 4) null else Commit(part[0], part[1], part[2].toLongOrNull() ?: 0, part[3])
        }

    suspend fun branches(root: String): List<String> =
        run(git(root, "for-each-ref --sort=-committerdate --count=100 --format='%(refname:short)' refs/heads"), 20).output.lines().filter(String::isNotBlank)

    suspend fun files(root: String): List<String> =
        withContext(Dispatchers.Default) {
            run(git(root, "ls-files -z --cached --others --exclude-standard") + " 2>/dev/null | head -c 900000", 30).output.split('\u0000').filter(String::isNotBlank)
        }

    suspend fun stage(root: String, file: ChangedFile) = act(root, "add -A -- ${quote(file.path)}")
    suspend fun unstage(root: String, file: ChangedFile) =
        // Before the first commit there is nothing to restore from.
        act(root, "rev-parse -q --verify HEAD >/dev/null && " + git(root, "restore --staged -- ${listOfNotNull(file.from, file.path).joinToString(" ") { quote(it) }}") +
            " || " + git(root, "rm -q --cached -- ${quote(file.path)}"))
    suspend fun discard(root: String, file: ChangedFile) = act(root,
        if (file.area == ChangeArea.Untracked) "clean -f -q -- ${quote(file.path)}" else "restore --worktree -- ${quote(file.path)}")
    suspend fun commit(root: String, message: String) = act(root, "commit -m ${quote(message)}", 120)
    suspend fun push(root: String, branch: String, upstream: Boolean) =
        act(root, if (upstream) "push" else "push -u origin ${quote(branch)}", 120)

    /** Returns an error to show, or null. */
    private suspend fun act(root: String, args: String, seconds: Int = 40): String? {
        val result = run("GIT_SSH_COMMAND='ssh -oBatchMode=yes'; export GIT_SSH_COMMAND; " + git(root, args).replace("GIT_OPTIONAL_LOCKS=0 ", "") + " 2>&1", seconds)
        return if (result.exit == 0) null else result.output.trim().takeLast(600).ifEmpty { "Git stopped with code ${result.exit}." }
    }

    private fun commitId(value: String) = value.also { require(Regex("[0-9a-f]{7,64}").matches(it)) }
}

/** Added, removed, and whether git calls it binary. */
internal typealias LineCount = Triple<Int, Int, Boolean>

internal fun parseNumstat(text: String): Map<String, LineCount> = buildMap {
    val parts = text.split('\u0000')
    var i = 0
    while (i < parts.size) {
        val row = parts[i++].trimStart('\n').split('\t', limit = 3)
        if (row.size < 3) continue
        // A rename leaves the path empty and puts the old and new names in the next two fields.
        val path = row[2].ifEmpty { i += 2; parts.getOrNull(i - 1).orEmpty() }
        if (path.isNotEmpty()) put(path, Triple(row[0].toIntOrNull() ?: 0, row[1].toIntOrNull() ?: 0, row[0] == "-"))
    }
}

internal fun parseStatus(root: String, text: String, work: Map<String, LineCount>, index: Map<String, LineCount>): GitStatus {
    var branch = ""
    var upstream: String? = null
    var ahead = 0
    var behind = 0
    val files = mutableListOf<ChangedFile>()
    fun add(path: String, codes: String, from: String? = null) {
        fun file(area: ChangeArea, status: Char, count: LineCount?) =
            ChangedFile(path, area, status, from.takeIf { area == ChangeArea.Staged }, count?.first ?: 0, count?.second ?: 0, count?.third ?: false)
        if (codes[0] != '.') files += file(ChangeArea.Staged, codes[0], index[path])
        if (codes[1] != '.') files += file(ChangeArea.Unstaged, codes[1], work[path])
    }
    val parts = text.split('\u0000')
    var i = 0
    while (i < parts.size) {
        val row = parts[i++]
        when {
            row.startsWith("# branch.head ") -> branch = row.removePrefix("# branch.head ").let { if (it == "(detached)") "Detached" else it }
            row.startsWith("# branch.upstream ") -> upstream = row.removePrefix("# branch.upstream ")
            row.startsWith("# branch.ab ") -> row.removePrefix("# branch.ab ").split(' ').let {
                ahead = it.getOrNull(0)?.toIntOrNull() ?: 0
                behind = -(it.getOrNull(1)?.toIntOrNull() ?: 0)
            }
            row.startsWith("1 ") -> row.split(' ', limit = 9).takeIf { it.size == 9 && it[1].length == 2 }?.let { add(it[8], it[1]) }
            row.startsWith("2 ") -> {
                val from = parts.getOrNull(i++)
                row.split(' ', limit = 10).takeIf { it.size == 10 && it[1].length == 2 }?.let { add(it[9], it[1], from) }
            }
            row.startsWith("u ") -> row.split(' ', limit = 11).takeIf { it.size == 11 }?.let { files += ChangedFile(it[10], ChangeArea.Unstaged, 'U') }
            row.startsWith("? ") -> files += ChangedFile(row.drop(2), ChangeArea.Untracked, 'A')
        }
    }
    return GitStatus(root, branch, upstream, ahead, behind, files.sortedWith(compareBy({ it.area }, { it.path })))
}

/** Reads one file's unified diff. Text before the first hunk is the header. */
internal fun parseDiff(text: String): FileChanges {
    val lines = mutableListOf<CodeLine>()
    var old = 0
    var new = 0
    var inside = false
    var binary = false
    for (line in text.split('\n')) {
        val hunk = if (line.startsWith("@@")) Regex("^@@ -(\\d+)(?:,\\d+)? \\+(\\d+)").find(line) else null
        when {
            hunk != null -> {
                val start = hunk.groupValues[2].toInt()
                val hidden = if (inside) start - new else start - 1
                if (hidden > 0) lines += CodeLine('…', "$hidden", null, null)
                old = hunk.groupValues[1].toInt()
                new = start
                inside = true
            }
            !inside -> if (line.startsWith("Binary files ") || line.startsWith("GIT binary patch")) binary = true
            line.startsWith("+") -> lines += CodeLine('+', line.drop(1).removeSuffix("\r"), null, new++)
            line.startsWith("-") -> lines += CodeLine('-', line.drop(1).removeSuffix("\r"), old++, null)
            line.startsWith(" ") -> lines += CodeLine(' ', line.drop(1).removeSuffix("\r"), old++, new++)
        }
    }
    return FileChanges(lines, binary)
}

/** The part of a changed line that differs from its counterpart, or null when most of it changed. */
internal fun changedSpan(line: String, other: String): IntRange? {
    var start = 0
    val shortest = minOf(line.length, other.length)
    while (start < shortest && line[start] == other[start]) start++
    var end = 0
    while (end < shortest - start && line[line.length - 1 - end] == other[other.length - 1 - end]) end++
    val span = start until line.length - end
    return span.takeIf { !it.isEmpty() && start + end >= line.length / 3 }
}
