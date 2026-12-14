package com.shelly.app.ui.sftp

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.shelly.app.ui.theme.ShellPalette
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

private val tokens =
    Regex(
        """#[^\n]*|//[^\n]*|"[^"\n]*"|'[^'\n]*'|\b(def|fun|class|function|return|const|let|var|val|import|from|if|elif|then|fi|else|sudo|echo|server|location|listen|proxy_pass|true|false|null|None|[0-9]+)\b|</?[a-zA-Z-]+|(?<![\w.-])[\w.-]++(?=[:=])"""
    )
internal fun codeColors(palette: ShellPalette) = VisualTransformation { input ->
    val transformed = TabsAsSpaces.filter(input)
    val s = transformed.text.text
    val result = buildAnnotatedString {
        append(s)
        if (s.length <= 131072)
            for (m in tokens.findAll(s)) {
                val color =
                    when (m.value.first()) {
                        '#',
                        '/' -> palette.Offline
                        '"',
                        '\'' -> palette.Online
                        else -> palette.Lilac
                    }
                addStyle(SpanStyle(color = color), m.range.first, m.range.last + 1)
            }
    }
    TransformedText(result, transformed.offsetMapping)
}

internal class UndoBuffer {
    val back = ArrayDeque<TextFieldValue>()
    val next = ArrayDeque<TextFieldValue>()
    var spaces by mutableIntStateOf(4)

    fun push(value: TextFieldValue) {
        if (back.size >= 30) back.removeFirst()
        back.addLast(value)
        next.clear()
    }

    fun input(prev: TextFieldValue, edit: TextFieldValue): TextFieldValue {
        if (prev.text == edit.text) return edit
        push(prev)
        val end = edit.selection.start
        if (end == 0 || edit.text.length != prev.text.length + 1 || edit.text[end - 1] != '\n')
            return edit
        val line = edit.text.substring(0, end - 1).substringAfterLast('\n')
        val pad =
            line.takeWhile { it == ' ' || it == '\t' } +
                if (line.trimEnd().lastOrNull() in listOf(':', '{', '[')) " ".repeat(spaces) else ""
        return TextFieldValue(
            edit.text.substring(0, end) + pad + edit.text.substring(end),
            TextRange(end + pad.length),
        )
    }
}

@Composable
internal fun EditTools(preview: FilePreviewState, original: String) {
    val pos = preview.position
    val current = pos.draft ?: return
    val history = pos.undo
    var tool by remember(pos) { mutableStateOf("") }
    var find by remember(pos) { mutableStateOf("") }
    var replace by remember(pos) { mutableStateOf("") }
    val key =
        "revision." +
            preview.draftKey(
                com.shelly.app.di.ServiceLocator.repo
                    .host(preview.location.hostId)
                    ?.endpoint
                    .orEmpty()
            )
    Actions {
        TextButton({
            history.back.removeLastOrNull()?.let {
                history.next.addLast(current)
                pos.draft = it
            }
        }) {
            Text("Undo")
        }
        TextButton({
            history.next.removeLastOrNull()?.let {
                history.back.addLast(current)
                pos.draft = it
            }
        }) {
            Text("Redo")
        }
        for (t in listOf("Find", "Line", "Changes", "Revisions")) TextButton({ tool = t }) {
            Text(t)
        }
        TextButton({ history.spaces = if (history.spaces == 4) 2 else 4 }) {
            Text("Indent ${history.spaces}")
        }
        TextButton({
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
        AlertDialog(
            onDismissRequest = { tool = "" },
            title = { Text(tool) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    when (tool) {
                        "Changes" -> Text(changes(original, current.text))
                        "Revisions" -> {
                            val saved =
                                runCatching { JSONArray(storage.note(key)) }
                                    .getOrDefault(JSONArray())
                            Text("Restore into the draft, then review Changes before saving.")
                            if (saved.length() == 0) Text("No saved versions yet.")
                            for (i in saved.length() - 1 downTo 0) {
                                val rev = saved.getJSONObject(i)
                                TextButton({
                                    history.push(current)
                                    pos.draft = TextFieldValue(rev.getString("text"))
                                    tool = ""
                                }) {
                                    Text(rev.getString("time"))
                                }
                            }
                        }
                        else -> {
                            OutlinedTextField(
                                find,
                                { find = it },
                                label = { Text(if (tool == "Line") "Line number" else "Search") },
                            )
                            if (tool == "Find") {
                                OutlinedTextField(
                                    replace,
                                    { replace = it },
                                    label = { Text("Replace with") },
                                )
                                TextButton(
                                    {
                                        history.push(current)
                                        pos.draft =
                                            TextFieldValue(current.text.replace(find, replace))
                                        tool = ""
                                    },
                                    enabled = find.isNotEmpty(),
                                ) {
                                    Text("Replace all")
                                }
                            }
                            Button({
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
                            }) {
                                Text("Go")
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ tool = "" }) { Text("Close") } },
        )
}
