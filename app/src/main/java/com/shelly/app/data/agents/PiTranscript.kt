package com.shelly.app.data.agents

import org.json.JSONObject

/**
 * Pi's session file. Every row names the one before it, so the file holds a tree: going back to an earlier message starts
 * a new branch. Only the branch that ends in the last row is shown.
 */
internal class PiTranscript : TranscriptReader() {
    private val rowsById = linkedMapOf<String, JSONObject>()
    private var leaf: String? = null

    override fun clear() { super.clear(); rowsById.clear(); leaf = null }

    override fun read(row: JSONObject) {
        val id = row.text("id")
        if (row.text("type") == "session" || id.isEmpty()) return
        val parent = row.text("parentId").ifEmpty { null }
        val moved = leaf != null && parent != leaf
        rowsById[id] = row
        leaf = id
        if (!moved) return apply(id, row)
        val branch = generateSequence(row) { rowsById[it.text("parentId")] }.take(rowsById.size + 1).toList().asReversed()
        cut(0)
        for (one in branch) runCatching { apply(one.text("id"), one) }
    }

    private fun apply(id: String, row: JSONObject) {
        when (row.text("type")) {
            "message" -> row.optJSONObject("message")?.let { message(id, it) }
            "session_info" -> title = row.text("name").ifBlank { title }
            "model_change" -> model = row.text("modelId").ifBlank { model }
            "compaction" -> put(ChatItem.Notice(id, "Conversation compacted", true))
            "branch_summary" -> put(ChatItem.Notice(id, "Continued from an earlier point", true))
            "custom_message" -> if (row.optBoolean("display")) (row.opt("content") as? String ?: blockText(row.opt("content"))).takeIf(String::isNotBlank)
                ?.let { put(ChatItem.Notice(id, it.trim().clip(2_000), true)) }
            "custom" -> row.optJSONObject("data")?.let { custom(row.text("customType"), it) }
        }
    }

    /** Rows that add-ons keep for themselves. */
    private fun custom(type: String, data: JSONObject) {
        when (type) {
            "plan-mode" -> mode = if (data.optBoolean("active")) "plan" else null
            "subagents:record" -> change({ it.ref.isNotEmpty() && (it.ref == "agent:" + data.text("id") || it.ref == data.text("sessionFile")) }) {
                copy(ref = data.text("sessionFile").ifEmpty { ref }, running = data.text("status") in setOf("queued", "running"))
            }
            "pi-tasks:event" -> {
                val status = when (data.text("type")) {
                    "task.created" -> "pending"; "task.completed" -> "done"; "task.cancelled" -> "cancelled"; "task.updated" -> data.text("status"); else -> return
                }
                tasks.update(data.text("taskId"), status, data.text("title"))
                putTasks()
            }
        }
    }

    private fun message(id: String, message: JSONObject) {
        val content = message.opt("content")
        when (message.text("role")) {
            "user" -> {
                val text = blockText(content).trim()
                val images = blockImages(content)
                if (text.isNotEmpty() || images.isNotEmpty()) put(ChatItem.Prompt(id, text, images))
            }
            "assistant" -> {
                model = message.text("model").ifBlank { model }
                if (content is String && content.isNotBlank()) put(ChatItem.Reply(id, content))
                message.optJSONArray("content").objects().forEachIndexed { index, block ->
                    when (block.text("type")) {
                        "text" -> if (block.text("text").isNotBlank()) put(ChatItem.Reply("$id.$index", block.text("text")))
                        "thinking" -> put(ChatItem.Thought("$id.$index", block.text("thinking").clip()))
                        "toolCall" -> call(block.text("id").ifEmpty { "$id.$index" }, block.text("name"), block.optJSONObject("arguments") ?: JSONObject())
                    }
                }
                when (message.text("stopReason")) {
                    "aborted" -> put(ChatItem.Notice("$id.end", "Stopped"))
                    "error" -> put(ChatItem.Notice("$id.end", message.text("errorMessage").ifBlank { "Pi reported an error" }.clip(2_000)))
                }
            }
            "toolResult" -> result(message, content)
            "bashExecution" -> put(ChatItem.Shell(id, message.text("command"), message.text("output").trimEnd().clip(), true,
                message.optBoolean("cancelled") || message.optInt("exitCode", 0) != 0))
        }
    }

    private fun call(id: String, name: String, input: JSONObject) {
        when (name) {
            "TaskCreate" -> tasks.create(id, input.text("subject"))
            "TaskUpdate" -> { tasks.update(input.text("taskId"), input.text("status"), input.text("subject")); putTasks() }
            "TaskList", "TaskGet" -> Unit
            else -> put(toolStep(id, name, input).let { step ->
                if (step.kind == StepKind.Task) step.copy(agents = listOf(SubAgent("", step.target.ifEmpty { "Subagent" }, true))) else step
            })
        }
    }

    private fun result(message: JSONObject, content: Any?) {
        val call = message.text("toolCallId")
        val details = message.optJSONObject("details")
        if (tasks.created(call, blockText(content))) return putTasks()
        val children = details?.optJSONArray("results").objects().filter { it.text("sessionFile").startsWith("/") }
            .map { SubAgent(it.text("sessionFile"), it.text("sessionName").ifEmpty { it.text("task").lineSequence().first().take(80) }.ifEmpty { it.text("agent") }, false) }
        finish(call) {
            copy(output = blockText(content).trimEnd().clip(), failed = message.optBoolean("isError"), images = blockImages(content),
                diff = patchDiff(details?.text("patch")?.ifEmpty { null } ?: details?.text("diff").orEmpty()).ifEmpty { diff },
                agents = children.ifEmpty {
                    val known = details?.text("agentId").orEmpty()
                    // Nothing to open, so the row's own result says it all.
                    if (known.isEmpty()) emptyList() else agents.map { it.copy(ref = "agent:$known", running = details?.text("status") in setOf("background", "queued", "running")) }
                })
        }
    }
}
