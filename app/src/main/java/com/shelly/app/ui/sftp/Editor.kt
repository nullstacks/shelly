package com.shelly.app.ui.sftp

import com.shelly.app.ui.theme.ItemGap
import com.shelly.app.ui.design.*

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import com.shelly.app.data.*
import com.shelly.app.ui.navigation.Actions
import org.json.JSONArray

internal fun changes(a: String, b: String): String {
    val left = a.lines()
    val right = b.lines()
    return buildString {
            for (i in 0 until maxOf(left.size, right.size)) {
                if (left.getOrNull(i) == right.getOrNull(i)) continue
                if (i < left.size) appendLine("− ${i+1}  ${left[i]}")
                if (i < right.size) appendLine("+ ${i+1}  ${right[i]}")
                if (length > 32000) {
                    append("… More differences")
                    break
                }
            }
        }
        .ifEmpty { "No differences" }
}

internal class UndoBuffer {
    private val back = ArrayDeque<(TextFieldValue) -> TextFieldValue>()
    private val next = ArrayDeque<TextFieldValue>()
    var spaces by mutableIntStateOf(4)

    fun clear() { back.clear(); next.clear() }

    private fun add(length: Int, restore: (TextFieldValue) -> TextFieldValue) {
        while (back.size >= (if (length > 128 * 1024) 10 else 30)) back.removeFirst()
        back.addLast(restore)
    }

    fun push(value: TextFieldValue) {
        add(value.text.length) { value }
        next.clear()
    }

    fun delta(start: Int, removed: String, inserted: Int, selection: TextRange) {
        add(removed.length) { current ->
            TextFieldValue(current.text.replaceRange(start, start + inserted, removed), selection)
        }
        next.clear()
    }

    fun undo(current: TextFieldValue): TextFieldValue? {
        val restore = back.removeLastOrNull() ?: return null
        next.addLast(current)
        return restore(current)
    }

    fun redo(current: TextFieldValue): TextFieldValue? {
        val restored = next.removeLastOrNull() ?: return null
        add(current.text.length) { current }
        return restored
    }

    fun indentation(line: String): String =
        line.takeWhile { it == ' ' || it == '\t' } +
            if (line.trimEnd().lastOrNull() in listOf(':', '{', '[')) " ".repeat(spaces) else ""

    fun input(prev: TextFieldValue, edit: TextFieldValue): TextFieldValue {
        if (prev.text == edit.text) return edit
        push(prev)
        val end = edit.selection.start
        if (end == 0 || edit.text.length != prev.text.length + 1 || edit.text[end - 1] != '\n')
            return edit
        val line = edit.text.substring(edit.text.lastIndexOf('\n', end - 2) + 1, end - 1)
        val pad = indentation(line)
        if (pad.isEmpty()) return edit
        return TextFieldValue(
            edit.text.substring(0, end) + pad + edit.text.substring(end),
            TextRange(end + pad.length),
        )
    }
}

@Composable
internal fun EditTools(preview: FilePreviewState, original: String) {
    val pos = preview.position
    if (pos.seed == null) return
    val history = pos.undo
    var tool by remember(pos) { mutableStateOf("") }
    var find by remember(pos) { mutableStateOf("") }
    var replace by remember(pos) { mutableStateOf("") }
    Actions {
        ShellyTextButton({
            pos.draft?.let(history::undo)?.let { pos.draft = it }
        }) {
            Text("Undo")
        }
        ShellyTextButton({
            pos.draft?.let(history::redo)?.let { pos.draft = it }
        }) {
            Text("Redo")
        }
        for (t in listOf("Find", "Line", "Changes", "Revisions")) ShellyTextButton({ tool = t }) {
            Text(t)
        }
        ShellyTextButton({ history.spaces = if (history.spaces == 4) 2 else 4 }) {
            Text("Indent ${history.spaces}")
        }
        ShellyTextButton({
            val current = pos.draft ?: return@ShellyTextButton
            val i = current.selection.start
            history.push(current)
            pos.draft =
                TextFieldValue(
                    current.text.replaceRange(i, i, " ".repeat(history.spaces)),
                    TextRange(i + history.spaces),
                )
        }) {
            Text("Tab")
        }
    }
    if (tool.isNotEmpty())
        ShellyAlert(presentation = Presentation.Form, ownsScroll = true,
            onDismissRequest = { tool = "" },
            title = { Text(tool) },
            text = {
                val current = pos.draft ?: return@ShellyAlert
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                    when (tool) {
                        "Changes" -> Text(changes(original, current.text))
                        "Revisions" -> {
                            val key = remember(pos) {
                                val host = com.shelly.app.di.ServiceLocator.repo.host(preview.location.hostId)
                                "revision." + preview.draftKey(host?.endpoint.orEmpty())
                            }
                            val saved =
                                runCatching { JSONArray(storage.note(key)) }
                                    .getOrDefault(JSONArray())
                            Text("Restore into the draft, then review Changes before saving.")
                            if (saved.length() == 0) Text("No saved versions yet.")
                            for (i in saved.length() - 1 downTo 0) {
                                val rev = saved.getJSONObject(i)
                                ShellyTextButton({
                                    history.push(current)
                                    pos.draft = TextFieldValue(rev.getString("text"))
                                    tool = ""
                                }) {
                                    Text(rev.getString("time"))
                                }
                            }
                        }
                        else -> {
                            ShellyField(
                                find,
                                { find = it },
                                label = { Text(if (tool == "Line") "Line number" else "Search") },
                            )
                            if (tool == "Find") {
                                ShellyField(
                                    replace,
                                    { replace = it },
                                    label = { Text("Replace with") },
                                )
                                ShellyTextButton(
                                    {
                                        history.push(current)
                                        pos.draft =
                                            TextFieldValue(current.text.replace(find, replace))
                                        tool = ""
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = find.isNotEmpty(),
                                ) {
                                    Text("Replace all")
                                }
                            }
                            ShellyButton({
                                val s = current.text
                                val start =
                                    if (tool == "Line") {
                                        val line =
                                            (find.toIntOrNull() ?: 1).coerceIn(
                                                1,
                                                s.count { it == '\n' } + 1,
                                            )
                                        s.lineSequence().take(line - 1).sumOf { it.length + 1 }
                                    } else
                                        s.indexOf(find, current.selection.max).takeIf { it >= 0 }
                                            ?: s.indexOf(find)
                                if (start >= 0) {
                                    pos.draft =
                                        current.copy(
                                            selection =
                                                TextRange(
                                                    start,
                                                    if (tool == "Line") start
                                                    else start + find.length,
                                                )
                                        )
                                    tool = ""
                                }
                            }, Modifier.fillMaxWidth()) {
                                Text("Go")
                            }
                        }
                    }
                }
            },
            confirmButton = { ShellyTextButton({ tool = "" }) { Text("Close") } },
        )
}
