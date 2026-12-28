package com.shelly.app.data.agents

import org.json.JSONObject

/** The copy that Shelly's OpenCode plugin keeps, because OpenCode stores conversations in a database. A repeated id replaces the earlier row. */
internal class SharedTranscript : TranscriptReader() {
    override fun read(row: JSONObject) {
        val id = row.text("id").ifEmpty { return }
        val text = row.text("text")
        when (row.text("k")) {
            "meta" -> {
                title = row.text("title").ifBlank { null }
                model = row.text("model").ifBlank { null }
                mode = row.text("mode").ifBlank { null }
                branch = row.text("branch").ifBlank { null }
            }
            "prompt" -> put(ChatItem.Prompt(id, text, images(row)))
            "reply" -> put(ChatItem.Reply(id, text))
            "thought" -> put(ChatItem.Thought(id, text))
            "notice" -> put(ChatItem.Notice(id, text, text == "Conversation compacted"))
            "shell" -> put(ChatItem.Shell(id, row.text("command"), row.text("output").trimEnd(), row.optBoolean("done"), row.optInt("exit", 0) != 0))
            "step" -> step(id, row)
        }
    }

    private fun images(row: JSONObject) = row.optJSONArray("images").let { list -> if (list == null) emptyList() else (0 until list.length()).mapNotNull { (list.opt(it) as? String)?.let(::imageRef) } }

    private fun step(id: String, row: JSONObject) {
        val input = row.optJSONObject("input") ?: JSONObject()
        val tool = row.text("tool")
        val state = row.text("state")
        if (tool == "todowrite") {
            if (state != "failed" && tasks.replace(input.optJSONArray("todos")) { it.text("content") }) put(ChatItem.Tasks(id, tasks.lines))
            return
        }
        val base = toolStep(id, tool, input)
        val child = row.text("child")
        put(base.copy(output = row.text("output").trimEnd(), done = state != "running", failed = state == "failed", images = images(row),
            diff = patchDiff(row.text("patch")).ifEmpty { base.diff },
            agents = if (child.isEmpty()) emptyList() else listOf(SubAgent(child, base.target.ifEmpty { "Subagent" }, row.optBoolean("childRunning")))))
    }
}

/** A tool call by its usual name. Pi and OpenCode mostly agree on what tools do, but not on what to call them. */
internal fun toolStep(id: String, name: String, input: JSONObject): ChatItem.Step {
    fun first(vararg names: String) = names.firstNotNullOfOrNull { input.text(it).ifEmpty { null } }.orEmpty()
    fun step(kind: StepKind, verb: String, target: String, detail: String = "", diff: List<CodeLine> = emptyList()) =
        ChatItem.Step(id, kind, verb, target, detail.clip(), diff = diff)
    val path = first("path", "filePath", "file_path", "filename")
    return when (name.lowercase()) {
        "bash", "shell", "terminal", "execute_code" -> first("command", "code", "cmd").let { step(StepKind.Command, "Run", it, it) }
        "edit", "multiedit", "patch", "apply_patch" -> {
            val patch = first("patch", "patchText", "input")
            if (patch.trimStart().startsWith("*** Begin Patch")) return patchStep(id, patch)
            val edits = input.optJSONArray("edits").objects().ifEmpty { listOf(input) }
            step(StepKind.Edit, "Edit", shortPath(path), path, if (patch.isNotEmpty()) patchDiff(patch) else edits.flatMap { edit ->
                fun part(vararg names: String) = names.firstNotNullOfOrNull { edit.text(it).ifEmpty { null } }.orEmpty()
                plainDiff(part("oldText", "oldString", "old_string"), part("newText", "newString", "new_string"))
            })
        }
        "write", "write_file" -> step(StepKind.Edit, "Write", shortPath(path), path, plainDiff("", first("content")))
        "read", "read_file" -> step(StepKind.Read, "Read", shortPath(path), path)
        "view_image", "vision_analyze" -> first("path", "image_url", "filePath").let { step(StepKind.Read, "View", shortPath(it), it) }
        "grep", "glob", "find", "ls", "list", "search_files", "codesearch" -> step(StepKind.Search, "Search", first("pattern", "query").ifEmpty { path })
        "webfetch", "web_fetch", "web_extract", "browser_navigate" -> step(StepKind.Web, "Open", first("url").ifEmpty { input.optJSONArray("urls")?.optString(0).orEmpty() })
        "websearch", "web_search" -> step(StepKind.Web, "Search the web", first("query"))
        "task", "subagent", "agent", "delegate_task" -> step(StepKind.Task, "Subagent", first("description", "goal", "agent").ifEmpty { first("prompt", "task").lineSequence().first().take(80) }, first("prompt", "task", "context", "goal"))
        "question", "clarify", "ask_user", "ask_user_question" -> step(StepKind.Other, "Question",
            first("question").ifEmpty { input.optJSONArray("questions").objects().firstOrNull()?.text("question").orEmpty() })
        "skill", "skill_view" -> step(StepKind.Other, "Skill", first("name", "skill"))
        else -> step(StepKind.Other, name.replace("__", " · ").replace('_', ' ').ifEmpty { "Tool" }.replaceFirstChar { it.uppercaseChar() },
            first("description", "title", "name", "query").ifEmpty { path }.lineSequence().first(), if (input.length() == 0) "" else input.toString(2))
    }
}

/** A unified diff, which may cover several files. */
internal fun patchDiff(text: String): List<CodeLine> {
    if ("@@" !in text) return emptyList()
    val files = mutableListOf(StringBuilder())
    val lines = text.lines()
    lines.forEachIndexed { index, line ->
        if (line.startsWith("diff --git ") || line.startsWith("Index: ") || line.startsWith("--- ") && lines.getOrNull(index + 1)?.startsWith("+++ ") == true) files += StringBuilder()
        files.last().append(line).append('\n')
    }
    return files.map { parseDiff(it.toString()).lines }.filter { it.isNotEmpty() }.reduceOrNull { all, next -> all + CodeLine('…', "", null, null) + next }.orEmpty().take(1_000)
}
