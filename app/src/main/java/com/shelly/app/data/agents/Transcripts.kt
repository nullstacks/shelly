package com.shelly.app.data.agents

import com.shelly.app.ui.ai.agent.fileDiff
import org.json.JSONArray
import org.json.JSONObject

internal enum class StepKind { Command, Edit, Read, Search, Web, Task, Plan, Other }

internal sealed interface ChatItem {
    val id: String

    data class Prompt(override val id: String, val text: String, val images: List<String> = emptyList()) : ChatItem
    data class Reply(override val id: String, val text: String) : ChatItem
    data class Thought(override val id: String, val text: String) : ChatItem
    /** [quiet] notices only mark a place in the conversation. */
    data class Notice(override val id: String, val text: String, val quiet: Boolean = false) : ChatItem
    /** A command you ran yourself with "!". */
    data class Shell(override val id: String, val command: String, val output: String = "", val done: Boolean = false, val failed: Boolean = false) : ChatItem
    /** The whole checklist at this moment. */
    data class Tasks(override val id: String, val lines: List<TaskLine>) : ChatItem
    data class Plan(override val id: String, val text: String) : ChatItem
    data class Step(
        override val id: String, val kind: StepKind, val verb: String, val target: String,
        val input: String = "", val output: String = "", val done: Boolean = false, val failed: Boolean = false, val declined: Boolean = false,
        val diff: List<CodeLine> = emptyList(), val images: List<String> = emptyList(), val agents: List<SubAgent> = emptyList(),
    ) : ChatItem {
        val added get() = diff.count { it.kind == '+' }
        val removed get() = diff.count { it.kind == '-' }
    }
}

internal enum class TaskState(val label: String) { Waiting("Not started"), Current("In progress"), Done("Done"), Skipped("Skipped") }
internal data class TaskLine(val id: String, val text: String, val state: TaskState)

/** [ref] is the path of its own conversation, or "agent:ID" or "tool:ID" for the host to look up. Empty when there is none. */
internal data class SubAgent(val ref: String, val title: String, val running: Boolean)

/**
 * Builds a conversation from an agent's own transcript file. Neither format is a promised interface, so rows that are
 * unknown, broken or incomplete are skipped, never guessed at.
 */
internal abstract class TranscriptReader {
    private val order = linkedMapOf<String, ChatItem>()
    protected val tasks = TaskBoard()
    private var next = 0
    var title: String? = null
        protected set
    var branch: String? = null
        protected set
    var mode: String? = null
        protected set
    var model: String? = null
        protected set
    /** Rows that were valid JSON, understood or not. */
    var rows = 0
        private set
    val items: List<ChatItem> get() = order.values.toList()

    fun add(line: String) {
        if (line.isBlank()) return
        val row = runCatching { JSONObject(line) }.getOrNull() ?: return
        rows++
        runCatching { read(row) }
    }

    open fun clear() { order.clear(); tasks.clear(); title = null; branch = null; mode = null; model = null; rows = 0 }

    protected abstract fun read(row: JSONObject)
    protected fun id() = "i" + next++
    protected fun put(item: ChatItem) { order[item.id] = item }
    protected fun finish(id: String, change: ChatItem.Step.() -> ChatItem.Step) {
        (order[id] as? ChatItem.Step)?.let { order[id] = it.change().copy(done = true) }
    }
    protected val size get() = order.size
    protected fun has(id: String) = id in order
    protected fun change(match: (SubAgent) -> Boolean, change: SubAgent.() -> SubAgent) {
        for (item in order.values.toList()) if (item is ChatItem.Step && item.agents.any(match))
            order[item.id] = item.copy(agents = item.agents.map { if (match(it)) it.change() else it })
    }
    /** Drops everything after the first [count] items. */
    protected fun cut(count: Int) {
        order.keys.drop(count).forEach(order::remove)
        tasks.restore((order.values.lastOrNull { it is ChatItem.Tasks } as? ChatItem.Tasks)?.lines.orEmpty())
    }
    protected fun putTasks() { if (tasks.lines.isNotEmpty()) put(ChatItem.Tasks(id(), tasks.lines)) }

    companion object {
        fun of(kind: AgentKind): TranscriptReader? = when (kind) {
            AgentKind.Claude -> ClaudeTranscript()
            AgentKind.Codex -> CodexTranscript()
            AgentKind.Pi -> PiTranscript()
            AgentKind.OpenCode -> SharedTranscript()
            else -> null
        }
    }
}

/** Agents change tasks one at a time. This keeps the whole list. */
internal class TaskBoard {
    private val all = linkedMapOf<String, TaskLine>()
    /** Tasks being created, by the call that creates them. They get their number with its result. */
    private val creating = mutableMapOf<String, String>()
    val lines get() = all.values.toList()

    fun clear() { all.clear(); creating.clear() }
    fun restore(lines: List<TaskLine>) { all.clear(); lines.forEach { all[it.id] = it } }
    fun create(call: String, text: String) { creating[call] = text }
    /** True when [call] created a task. */
    fun created(call: String, result: String): Boolean {
        val text = creating.remove(call) ?: return false
        val id = Regex("#(\\w+)").find(result)?.groupValues?.get(1) ?: return false
        if (all.isNotEmpty() && all.values.all { it.state == TaskState.Done || it.state == TaskState.Skipped }) all.clear()
        all[id] = TaskLine(id, text, TaskState.Waiting)
        return true
    }
    fun update(id: String, status: String, text: String) {
        if (id.isEmpty()) return
        if (status == "deleted") { all.remove(id); return }
        val old = all[id] ?: TaskLine(id, "Task $id", TaskState.Waiting)
        all[id] = old.copy(text = text.ifBlank { old.text }, state = state(status) ?: old.state)
    }
    fun replace(list: JSONArray?, text: (JSONObject) -> String): Boolean {
        val lines = list.objects().mapIndexedNotNull { index, item -> text(item).takeIf(String::isNotBlank)?.let { TaskLine("$index", it, state(item.text("status")) ?: TaskState.Waiting) } }
        if (lines.isEmpty()) return false
        restore(lines)
        return true
    }
    private fun state(status: String) = when (status) {
        "pending", "todo", "blocked" -> TaskState.Waiting
        "in_progress", "active" -> TaskState.Current
        "completed", "done" -> TaskState.Done
        "cancelled", "canceled", "skipped" -> TaskState.Skipped
        else -> null
    }
}

internal const val OutputLimit = 20_000
internal fun String.clip(limit: Int = OutputLimit) = if (length <= limit) this else take(limit) + "\n… ${length - limit} more characters"
internal fun JSONArray?.objects() = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)
internal fun JSONObject.text(name: String) = (opt(name) as? String).orEmpty()
internal fun shortPath(path: String) = path.trimEnd('/').substringAfterLast('/').ifEmpty { path }

/** A tool result is either text or a list of blocks. */
internal fun blockText(value: Any?): String = when (value) {
    is String -> value
    is JSONArray -> value.objects().joinToString("\n") { it.text("text") }.trim()
    is JSONObject -> value.text("text").ifEmpty { value.text("content") }
    else -> ""
}

private val embedded = Regex("@B64:\\d+:\\d+")

/** Where to get an image: a path, a web address, small inline data, or "@B64:row:number" for one the host left out of the row. */
internal fun imageRef(value: String, data: Boolean = false): String? = embedded.find(value)?.value ?: when {
    value.isBlank() -> null
    data -> "data:;base64,$value"
    value.startsWith("file://") -> android.net.Uri.decode(value.removePrefix("file://"))
    value.startsWith("data:") || value.startsWith("/") || value.startsWith("~/") || value.startsWith("https://") -> value
    else -> null
}

/** Images among the blocks of a message or a tool's result, in any of the forms agents use. */
internal fun blockImages(value: Any?): List<String> = (value as? JSONArray).objects().filter { "image" in it.text("type").lowercase() }.mapNotNull { block ->
    val source = block.optJSONObject("source")
    val data = source?.text("data")?.ifEmpty { null } ?: block.text("data").ifEmpty { null }
    if (data != null) imageRef(data, true)
    else listOf(source?.text("url"), block.text("image_url"), block.optJSONObject("image_url")?.text("url"), block.text("url"), block.text("path")).firstNotNullOfOrNull { it?.let(::imageRef) }
}

internal fun worked(millis: Long): String? = (millis / 1000).takeIf { it >= 60 }?.let { "Worked for " + if (it < 3_600) "${it / 60}m ${it % 60}s" else "${it / 3_600}h ${it % 3_600 / 60}m" }

internal class ClaudeTranscript : TranscriptReader() {
    /** How much of the conversation there was after each row. */
    private val places = mutableMapOf<String, Int>()
    override fun clear() { super.clear(); places.clear() }

    /** Its own conversation, where every row is marked as a subagent's. */
    var inside = false

    override fun read(row: JSONObject) {
        accept(row)
        row.text("uuid").takeIf(String::isNotEmpty)?.let { places[it] = size }
    }

    private fun accept(row: JSONObject) {
        when (row.text("type")) {
            "ai-title" -> { row.text("aiTitle").takeIf(String::isNotBlank)?.let { title = it }; return }
            "custom-title" -> { row.text("customTitle").takeIf(String::isNotBlank)?.let { title = it }; return }
            "summary" -> { if (title == null) title = row.text("summary").ifBlank { null }; return }
            "permission-mode" -> { mode = row.text("permissionMode").ifBlank { mode }; return }
            "system" -> {
                if (row.optBoolean("isSidechain") && !inside) return
                when (row.text("subtype")) {
                    "compact_boundary" -> put(ChatItem.Notice(id(), "Conversation compacted", true))
                    "turn_duration" -> worked(row.optLong("durationMs"))?.let { put(ChatItem.Notice(id(), it, true)) }
                }
                return
            }
            "user", "assistant" -> Unit
            else -> return
        }
        // Subagents keep their own thread. Their result arrives in the main one.
        if (row.optBoolean("isSidechain") && !inside || row.optBoolean("isMeta") || row.optBoolean("isCompactSummary")) return
        row.text("gitBranch").takeIf(String::isNotBlank)?.let { branch = it }
        row.text("permissionMode").takeIf(String::isNotBlank)?.let { mode = it }
        val message = row.optJSONObject("message") ?: return
        val content = message.opt("content")
        if (row.text("type") == "assistant") {
            message.text("model").takeIf { it.isNotEmpty() && !it.startsWith("<") }?.let { model = it }
            if (content is String) { if (content.isNotBlank()) put(ChatItem.Reply(id(), content)); return }
            for (block in (content as? JSONArray).objects()) when (block.text("type")) {
                "text" -> if (block.text("text").isNotBlank()) put(ChatItem.Reply(id(), block.text("text")))
                "thinking" -> put(ChatItem.Thought(id(), block.text("thinking").clip()))
                // ToolSearch only loads other tools. It says nothing about the work.
                "tool_use" -> call(block.text("id").ifEmpty { id() }, block.text("name"), block.optJSONObject("input") ?: JSONObject())
            }
            return
        }
        if (content is String) return prompt(row, content, emptyList())
        val blocks = (content as? JSONArray).objects()
        for (block in blocks) if (block.text("type") == "tool_result") {
            val result = row.optJSONObject("toolUseResult")
            val call = block.text("tool_use_id")
            if (tasks.created(call, blockText(block.opt("content")))) putTasks()
            finish(call) {
                val patch = patchLines(result?.optJSONArray("structuredPatch"))
                copy(output = blockText(block.opt("content")).clip(), failed = block.optBoolean("is_error"), declined = block.optBoolean("is_error") &&
                    (row.optJSONObject("permissionDecision")?.optString("decision") == "reject" || row.optString("toolUseResult").startsWith("User rejected")), diff = patch.ifEmpty { diff },
                    images = blockImages(block.opt("content")), agents = agents.map {
                        it.copy(ref = result?.text("agentId")?.ifEmpty { null }?.let { id -> "agent:$id" } ?: it.ref, running = result?.text("status") == "async_launched")
                    })
            }
        }
        val text = blocks.filter { it.text("type") == "text" }.joinToString("\n") { it.text("text") }
        val images = blockImages(content)
        if (text.isNotBlank() || images.isNotEmpty()) prompt(row, text, images)
    }

    private fun call(id: String, name: String, input: JSONObject) {
        when (name) {
            "ToolSearch" -> Unit
            "TaskCreate" -> tasks.create(id, input.text("subject"))
            "TaskUpdate" -> { tasks.update(input.text("taskId"), input.text("status"), input.text("subject")); putTasks() }
            "TodoWrite" -> if (tasks.replace(input.optJSONArray("todos")) { it.text("content") }) putTasks()
            "TaskList", "TaskGet" -> Unit
            "Agent", "Task" -> put(claudeStep(id, name, input).copy(agents = listOf(SubAgent("tool:$id", input.text("description").ifEmpty { "Subagent" }, true))))
            else -> put(claudeStep(id, name, input))
        }
    }

    private fun between(raw: String, tag: String) = Regex("<$tag>(.*?)</$tag>", RegexOption.DOT_MATCHES_ALL).find(raw)?.groupValues?.get(1)

    private fun prompt(row: JSONObject, raw: String, images: List<String>) {
        // After a rewind, the new message continues from an earlier row. What came after that row was abandoned.
        places[row.text("parentUuid")]?.let { if (it < size) cut(it) }
        between(raw, "bash-input")?.let { return put(ChatItem.Shell("shell-" + id(), it.trim())) }
        if (raw.startsWith("<bash-stdout>") || raw.startsWith("<bash-stderr>")) {
            val last = items.lastOrNull() as? ChatItem.Shell ?: return
            val output = listOf(between(raw, "bash-stdout"), between(raw, "bash-stderr")).filterNot { it.isNullOrBlank() }.joinToString("\n")
            return put(last.copy(output = output.trim('\n').clip(), done = true))
        }
        if (raw.startsWith("<task-notification>")) {
            val call = between(raw, "tool-use-id")?.trim()
            val agent = between(raw, "task-id")?.trim()
            return change({ it.ref == "tool:$call" || it.ref == "agent:$agent" }) { copy(running = false) }
        }
        if (raw.startsWith("[Request interrupted")) return put(ChatItem.Notice(id(), "Stopped"))
        val command = between(raw, "command-name")?.trim()
        if (command != null) {
            val args = between(raw, "command-args")?.trim().orEmpty()
            return put(ChatItem.Prompt(id(), ("/" + command.removePrefix("/") + " " + args).trim()))
        }
        if (raw.startsWith("<local-command-")) return
        val text = raw.replace(Regex("<system-reminder>.*?</system-reminder>", RegexOption.DOT_MATCHES_ALL), "")
            .let { if (images.isNotEmpty()) it.replace(Regex("\\[Image #\\d+]\\s*"), "") else it }.trim()
        if (text.isNotEmpty() || images.isNotEmpty()) put(ChatItem.Prompt(id(), text, images))
    }
}

internal fun claudeStep(id: String, name: String, input: JSONObject): ChatItem.Step {
    val path = input.text("file_path").ifEmpty { input.text("notebook_path") }
    fun step(kind: StepKind, verb: String, target: String, detail: String = "", diff: List<CodeLine> = emptyList()) =
        ChatItem.Step(id, kind, verb, target, detail.clip(), diff = diff)
    return when (name) {
        "Bash", "PowerShell" -> step(StepKind.Command, "Run", input.text("command"), input.text("command"))
        "Edit" -> step(StepKind.Edit, "Edit", shortPath(path), path, plainDiff(input.text("old_string"), input.text("new_string")))
        "MultiEdit" -> step(StepKind.Edit, "Edit", shortPath(path), path,
            input.optJSONArray("edits").objects().flatMap { plainDiff(it.text("old_string"), it.text("new_string")) })
        "Write" -> step(StepKind.Edit, "Write", shortPath(path), path, plainDiff("", input.text("content")))
        "NotebookEdit" -> step(StepKind.Edit, "Edit", shortPath(path), path, plainDiff("", input.text("new_source")))
        "Read" -> step(StepKind.Read, "Read", shortPath(path), path)
        "Grep", "Glob", "LS" -> step(StepKind.Search, "Search", input.text("pattern").ifEmpty { input.text("path") })
        "WebFetch" -> step(StepKind.Web, "Open", input.text("url"))
        "WebSearch" -> step(StepKind.Web, "Search the web", input.text("query"))
        "Agent", "Task" -> step(StepKind.Task, "Subagent", input.text("description"), input.text("prompt"))
        "ExitPlanMode" -> step(StepKind.Plan, "Plan", "", input.text("plan"))
        "AskUserQuestion" -> step(StepKind.Other, "Question",
            input.optJSONArray("questions").objects().firstOrNull()?.text("question").orEmpty())
        "TodoWrite", "TaskCreate", "TaskUpdate" -> step(StepKind.Other, "Update tasks", input.text("subject"))
        "Skill" -> step(StepKind.Other, "Skill", input.text("skill"))
        else -> step(StepKind.Other, name.removePrefix("mcp__").replace("__", " · ").ifEmpty { "Tool" },
            input.text("description").ifEmpty { input.text("path") }, if (input.length() == 0) "" else input.toString(2))
    }
}

internal fun plainDiff(before: String, after: String) = numbered(fileDiff(before, after).lines.map { it.kind to it.text })

private fun numbered(lines: List<Pair<Char, String>>) = lines.take(DiffLineLimit).map { CodeLine(it.first, it.second, null, null) }

private const val DiffLineLimit = 1_000

private fun patchLines(patch: JSONArray?): List<CodeLine> = patch.objects().flatMapIndexed { index, hunk ->
    var old = hunk.optInt("oldStart", 1)
    var new = hunk.optInt("newStart", 1)
    val lines = hunk.optJSONArray("lines") ?: JSONArray()
    val gap = if (index > 0) listOf(CodeLine('…', "", null, null)) else emptyList()
    gap + (0 until lines.length()).mapNotNull { i ->
        val text = lines.optString(i)
        when (text.firstOrNull()) {
            '+' -> CodeLine('+', text.drop(1), null, new++)
            '-' -> CodeLine('-', text.drop(1), old++, null)
            '\\' -> null
            else -> CodeLine(' ', text.drop(1), old++, new++)
        }
    }
}.take(DiffLineLimit)

internal class CodexTranscript : TranscriptReader() {
    /** Versions before 0.180 wrote prompts as events of their own, later ones as completed items. */
    private fun prompt(text: String, images: List<String>) {
        if (text.isNotBlank() || images.isNotEmpty()) put(ChatItem.Prompt(id(), text.trim(), images))
    }

    override fun read(row: JSONObject) {
        val body = row.optJSONObject("payload") ?: return
        when (row.text("type")) {
            "session_meta" -> branch = body.optJSONObject("git")?.text("branch")?.ifBlank { null } ?: branch
            "turn_context" -> {
                mode = (body.opt("approval_policy") as? String) ?: mode
                model = body.text("model").ifEmpty { null } ?: model
            }
            "compacted" -> put(ChatItem.Notice(id(), "Conversation compacted", true))
            // The model's own copy of a prompt also carries setup text, so use the event.
            "event_msg" -> when (body.text("type")) {
                "user_message" -> {
                    prompt(body.text("message"), (strings(body.optJSONArray("images")) + strings(body.optJSONArray("local_images"))).mapNotNull { imageRef(it) })
                }
                "item_completed" -> body.optJSONObject("item")?.let { item ->
                    when (item.text("type")) {
                        "UserMessage" -> prompt(item.optJSONArray("content").objects().joinToString("\n") { it.text("text") }, blockImages(item.opt("content")))
                        "CommandExecution" -> if (item.text("source").replace("_", "").equals("userShell", true)) shell(item.text("id"), item.opt("command"), item)
                    }
                }
                "exec_command_end" -> if (body.text("source") == "user_shell") shell(body.text("call_id"), body.opt("command"), body)
                "turn_aborted" -> put(ChatItem.Notice(id(), "Stopped"))
                "error" -> put(ChatItem.Notice(id(), body.text("message").ifBlank { "Codex reported an error" }))
                "task_complete" -> {
                    body.optJSONObject("error")?.let { error ->
                        // The message is often the service's own JSON.
                        val text = error.text("message")
                        val inner = runCatching { JSONObject(text).optJSONObject("error")?.text("message") }.getOrNull()
                        put(ChatItem.Notice(id(), (inner?.ifBlank { null } ?: text).ifBlank { "Codex reported an error" }))
                    }
                    worked(body.optLong("duration_ms"))?.let { put(ChatItem.Notice(id(), it, true)) }
                }
                "thread_name_updated" -> body.text("thread_name").takeIf(String::isNotBlank)?.let { title = it }
            }
            "response_item" -> item(body)
        }
    }

    private fun shell(id: String, command: Any?, result: JSONObject) {
        val exit = result.optInt("exit_code", 0)
        put(ChatItem.Shell("shell-$id", words(command), result.text("aggregated_output").trimEnd().clip(), true, exit != 0))
    }

    private fun reply(text: String) {
        // In plan mode the proposal is wrapped in a tag of its own.
        val plan = Regex("<proposed_plan>(.*?)</proposed_plan>", RegexOption.DOT_MATCHES_ALL).find(text) ?: return put(ChatItem.Reply(id(), text))
        text.take(plan.range.first).trim().takeIf(String::isNotEmpty)?.let { put(ChatItem.Reply(id(), it)) }
        put(ChatItem.Plan(id(), plan.groupValues[1].trim()))
        text.drop(plan.range.last + 1).trim().takeIf(String::isNotEmpty)?.let { put(ChatItem.Reply(id(), it)) }
    }

    private fun item(body: JSONObject) {
        val call = body.text("call_id").ifEmpty { body.text("id") }
        when (body.text("type")) {
            "message" -> if (body.text("role") == "assistant") {
                val text = body.optJSONArray("content").objects().joinToString("\n") { it.text("text") }
                if (text.isNotBlank()) reply(text)
            }
            "reasoning" -> body.optJSONArray("summary").objects().joinToString("\n") { it.text("text") }
                .takeIf(String::isNotBlank)?.let { put(ChatItem.Thought(id(), it.clip())) }
            "local_shell_call" -> words(body.optJSONObject("action")?.opt("command")).let {
                put(ChatItem.Step(call, StepKind.Command, "Run", it, it))
            }
            "function_call" -> if (body.text("name") == "update_plan") {
                val input = runCatching { JSONObject(body.text("arguments")) }.getOrNull()
                if (tasks.replace(input?.optJSONArray("plan")) { it.text("step") }) putTasks()
            } else put(codexStep(call, body.text("name"), body.text("arguments")))
            "custom_tool_call" -> put(codexStep(call, body.text("name"), body.text("input")))
            "function_call_output", "custom_tool_call_output" -> {
                val raw = body.opt("output")
                val nested = (raw as? String)?.takeIf { it.startsWith("{") }?.let { runCatching { JSONObject(it) }.getOrNull() }
                val text = nested?.text("output")?.ifEmpty { null } ?: blockText(raw)
                val exit = nested?.optJSONObject("metadata")?.optInt("exit_code", 0)
                    ?: Regex("(?m)^(?:Exit code:|Process exited with code) (\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val failed = exit != 0 || text.startsWith("exec_command failed")
                val note = Regex("Rejected\\(\\\\?\"(.*?)\\\\?\"\\)").find(text)?.groupValues?.get(1)?.takeIf { failed }
                val aborted = Regex("Wall time: [^\n]*\naborted by user\\s*").matches(text)
                val shown = note ?: if (text.startsWith("Chunk ID:")) text.substringAfter("\nOutput:\n", text) else text
                finish(call) { copy(output = shown.trimEnd().clip(), failed = failed || aborted, declined = note != null, images = images.ifEmpty { blockImages(raw) }) }
            }
        }
    }
}

private fun strings(list: JSONArray?) = if (list == null) emptyList() else (0 until list.length()).mapNotNull { list.opt(it) as? String }

private fun words(value: Any?): String = when (value) {
    is String -> value
    is JSONArray -> {
        val list = (0 until value.length()).map { value.optString(it) }
        // Most commands arrive as: bash -lc "the real command".
        if (list.size == 3 && list[1] in setOf("-lc", "-c")) list[2] else list.joinToString(" ")
    }
    else -> ""
}

internal fun codexStep(id: String, name: String, arguments: String): ChatItem.Step {
    val input = runCatching { JSONObject(arguments) }.getOrNull()
    val command = words(input?.opt("command") ?: input?.opt("cmd"))
    val patch = when {
        name == "apply_patch" -> input?.text("input")?.ifEmpty { null } ?: command.ifEmpty { arguments }
        command.trimStart().startsWith("apply_patch") -> command
        else -> null
    }
    if (patch != null) return patchStep(id, patch)
    return when {
        command.isNotEmpty() -> ChatItem.Step(id, StepKind.Command, "Run", command, command.clip())
        name == "view_image" -> input?.text("path").orEmpty().let { ChatItem.Step(id, StepKind.Read, "View", shortPath(it), images = listOfNotNull(imageRef(it))) }
        else -> ChatItem.Step(id, StepKind.Other, name.ifEmpty { "Tool" }, "", arguments.clip())
    }
}

/** The "*** Begin Patch" form that Codex and OpenCode use. */
internal fun patchStep(id: String, patch: String): ChatItem.Step {
    val files = Regex("(?m)^\\*\\*\\* (?:Add|Update|Delete) File: (.+)$").findAll(patch).map { it.groupValues[1].trim() }.toList()
    val target = shortPath(files.firstOrNull().orEmpty()) + if (files.size > 1) " and ${files.size - 1} more" else ""
    val lines = patch.lines().dropWhile { !it.startsWith("***") }.filter { !it.startsWith("***") }.map { line ->
        when (line.firstOrNull()) { '+' -> '+' to line.drop(1); '-' -> '-' to line.drop(1); '@' -> '…' to ""; else -> ' ' to line.drop(1) }
    }.dropWhile { it.first == '…' }.dropLastWhile { it.second.isBlank() && it.first == ' ' }
    return ChatItem.Step(id, StepKind.Edit, "Edit", target, files.joinToString("\n"), diff = numbered(lines))
}
