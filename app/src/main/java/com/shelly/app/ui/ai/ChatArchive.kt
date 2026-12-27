package com.shelly.app.ui.ai

import com.shelly.app.data.AiMessage
import com.shelly.app.data.ToolCall
import com.shelly.app.ui.ai.agent.*
import org.json.JSONArray
import org.json.JSONObject

/** Everything a chat needs to be read and continued later. Attachments and file contents are left out on purpose. */
internal class ChatContent(val turns: List<Exchange>, val items: List<AgentItem>, val messages: List<AiMessage>)

private const val PartLimit = 150_000

private fun middle(text: String, limit: Int) =
    if (text.length <= limit) text else text.bounded(limit / 3) + "\n… shortened …\n" + text.takeLast(limit * 2 / 3)

private fun <T> List<T>.newest(size: (T) -> Int): List<T> {
    var total = 0
    return takeLastWhile { total += size(it); total <= PartLimit }
}

private fun array(items: List<JSONObject>) = JSONArray().apply { items.forEach(::put) }
private fun <T> JSONArray?.read(block: (JSONObject) -> T): List<T> = if (this == null) emptyList() else List(length()) { block(getJSONObject(it)) }

/** Tool arguments are JSON, so hide secrets inside each value rather than in the raw text. */
private fun maskedArguments(raw: String): String = runCatching {
    fun clean(value: Any?): Any? = when (value) {
        is String -> masked(value)
        is JSONObject -> JSONObject().also { copy -> value.keys().forEach { copy.put(it, clean(value.get(it))) } }
        is JSONArray -> JSONArray().also { copy -> repeat(value.length()) { copy.put(clean(value.get(it))) } }
        else -> value
    }
    clean(JSONObject(raw)).toString()
}.getOrDefault("{}")

internal fun ChatContent.toJson(): JSONObject {
    val savedTurns = turns.map { turn ->
        turn.copy(question = masked(turn.question).bounded(16_000), answer = masked(turn.answer).bounded(16_000))
    }.newest { it.question.length + it.answer.length }.map { turn ->
        JSONObject().put("question", turn.question).put("answer", turn.answer).put("complete", turn.complete)
            .put("attached", turn.attached || turn.attachment.isNotBlank()).put("history", turn.historyCount)
    }
    val savedItems = items.map { item ->
        when (item) {
            is AgentItem.Question -> JSONObject().put("kind", "question").put("text", masked(item.text)).put("attached", item.attached)
            is AgentItem.Reply -> JSONObject().put("kind", "reply").put("text", masked(item.text).bounded(16_000))
            is AgentItem.Step -> item.step.let { step ->
                JSONObject().put("kind", "step").put("tool", step.tool).put("title", masked(step.title))
                    .put("state", (if (step.finished) step.state else StepState.Stopped).name)
                    .put("output", if (step.finished) middle(step.output, 4_000) else "Stopped when the chat was closed. This step may not have finished.")
                    .put("exit", step.exit ?: JSONObject.NULL).put("reverted", step.reverted).apply {
                        step.diff?.let { diff ->
                            put("added", diff.added).put("removed", diff.removed)
                            put("diff", JSONArray(diff.lines.take(400).map { it.kind + it.text }))
                        }
                    }
            }
        }
    }.newest { it.toString().length }
    val savedMessages = agentContext(messages).map { message ->
        JSONObject().put("role", message.role).put("text", masked(message.text)).put("callId", message.callId ?: JSONObject.NULL)
            .put("calls", array(message.calls.map {
                JSONObject().put("id", it.id).put("name", it.name).put("arguments", maskedArguments(it.arguments))
            }))
    }
    return JSONObject().put("turns", array(savedTurns)).put("items", array(savedItems)).put("messages", array(savedMessages))
}

internal fun chatContent(json: JSONObject) = ChatContent(
    json.optJSONArray("turns").read {
        Exchange(it.getString("question"), "", it.getString("answer"), it.getBoolean("complete"), it.getInt("history"), it.getBoolean("attached"))
    },
    json.optJSONArray("items").read {
        when (it.getString("kind")) {
            "question" -> AgentItem.Question(it.getString("text"), it.getBoolean("attached"))
            "reply" -> AgentItem.Reply(it.getString("text"))
            else -> AgentItem.Step(AgentStep(it.getString("tool"), it.getString("title"), StepState.valueOf(it.getString("state")),
                it.getString("output"), if (it.isNull("exit")) null else it.getInt("exit"),
                diff = it.optJSONArray("diff")?.let { lines ->
                    FileDiff(List(lines.length()) { at -> lines.getString(at).let { line -> DiffLine(line.first(), line.drop(1)) } },
                        it.getInt("added"), it.getInt("removed"))
                }, reverted = it.getBoolean("reverted")))
        }
    },
    json.optJSONArray("messages").read {
        AiMessage(it.getString("role"), it.getString("text"), it.optJSONArray("calls").read { call ->
            ToolCall(call.getString("id"), call.getString("name"), call.getString("arguments"))
        }, if (it.isNull("callId")) null else it.getString("callId"))
    },
)
