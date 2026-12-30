package com.shelly.app.ui.agents

import androidx.compose.runtime.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.shelly.app.data.agents.ChatItem
import com.shelly.app.data.agents.StepKind
import com.shelly.app.data.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class CatchUp(val first: String, val label: String)

private fun fingerprint(value: String) =
    java.util.UUID.nameUUIDFromBytes(value.toByteArray()).toString()

/** Reader IDs are local to a single subscription and can change on reconnect. */
internal fun ChatItem.marker(): String? = when (this) {
    is ChatItem.Step -> "step|$kind|$verb|$target|$input"
    is ChatItem.Reply -> "reply|$text"
    is ChatItem.Prompt -> "prompt|$text"
    is ChatItem.Shell -> "shell|$command"
    is ChatItem.Plan -> "plan|$text"
    else -> null
}?.let(::fingerprint)

internal fun catchUp(items: List<ChatItem>, seen: String): CatchUp? {
    if (seen.isBlank()) return null
    val start = items.indexOfLast { it.marker() == seen }
    // The host only returns a tail of the transcript. Avoid attributing old work to this absence.
    if (start < 0 || start == items.lastIndex) return null
    val newer = items.subList(start + 1, items.size)
    val completed = newer.filterIsInstance<ChatItem.Step>().filter { it.done }
    val files = completed.filter { it.kind == StepKind.Edit && !it.failed && !it.declined }
        .map { it.input.ifBlank { it.target } }.distinct().size
    val replies = newer.count { it is ChatItem.Reply }
    val failed = completed.count { it.failed }
    val parts = buildList {
        if (replies > 0) add(if (replies == 1) "1 reply" else "$replies replies")
        if (completed.isNotEmpty()) add(if (completed.size == 1) "1 step" else "${completed.size} steps")
        if (files > 0) add(if (files == 1) "1 edited file" else "$files edited files")
        if (failed > 0) add("$failed failed")
    }
    if (parts.isEmpty()) return null
    val first = newer.first { it is ChatItem.Reply || it is ChatItem.Step }
    return CatchUp(first.id, parts.joinToString(" · "))
}

/** Only a position fingerprint is saved. No transcript or output is copied to preferences. */
internal class ChatPosition {
    private val recent = mutableMapOf<String, String>()

    suspend fun load(key: String) = recent[key] ?: withContext(Dispatchers.IO) {
        runCatching { storage.note(key) }.getOrDefault("")
    }

    fun store(key: String, items: List<ChatItem>, scope: kotlinx.coroutines.CoroutineScope) {
        val marker = items.asReversed().firstNotNullOfOrNull { it.marker() } ?: return
        if (recent.put(key, marker) == marker) return
        scope.launch(Dispatchers.IO) { runCatching { storage.note(key, marker) } }
    }
}

@Composable
internal fun rememberCatchUp(desk: AgentDesk, session: AgentSession): MutableState<CatchUp?> {
    val file = LocalPictures.current?.file.orEmpty()
    val key = remember(desk, session.kind, file) { "agents.position." + fingerprint("${desk.hostId}|${session.kind.id}|$file") }
    val result = remember(key) { mutableStateOf<CatchUp?>(null) }
    var active by remember(key) { mutableStateOf(false) }
    var marker by remember(key) { mutableStateOf("") }
    var revision by remember(key) { mutableLongStateOf(0L) }
    if (file.isNotEmpty() && session.online) {
        LifecycleResumeEffect(key) {
            revision = desk.transcriptRevision
            active = true
            onPauseOrDispose {
                active = false
                if (desk.currentFile == file) desk.rememberPosition(key)
                result.value = null
                marker = ""
            }
        }
        LaunchedEffect(key, active) {
            if (active) marker = desk.position.load(key)
        }
        val items = desk.items
        val latest = desk.transcriptRevision
        LaunchedEffect(active, marker, latest, desk.currentFile) {
            if (active && marker.isNotEmpty() && desk.currentFile == file && items.isNotEmpty()) {
                val found = withContext(Dispatchers.Default) { catchUp(items, marker) }
                if (found != null) {
                    result.value = found
                    marker = ""
                } else if (latest != revision) {
                    // The first fresh host snapshot contained no changes.
                    marker = ""
                }
            }
        }
    }
    return result
}
