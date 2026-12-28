@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.shelly.app.ui.agents

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.agents.AgentState
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.launch

/** The word being typed after "@", with its start. */
internal fun mentionAt(value: TextFieldValue): Pair<Int, String>? {
    if (!value.selection.collapsed) return null
    val before = value.text.take(value.selection.start)
    val start = before.indexOfLast { it.isWhitespace() } + 1
    val word = before.drop(start)
    return if (word.startsWith("@")) start to word.drop(1) else null
}

/** Best matches first: names that start with [term], then names and paths that contain it. */
internal fun matchFiles(files: List<String>, term: String, count: Int = 8): List<String> {
    if (term.isEmpty()) return files.sortedBy { it.count { c -> c == '/' } }.take(count)
    fun rank(path: String): Int {
        val name = path.substringAfterLast('/')
        return when { name.startsWith(term, true) -> 0; name.contains(term, true) -> 1; path.contains(term, true) -> 2; else -> 9 }
    }
    return files.map { it to rank(it) }.filter { it.second < 9 }.sortedWith(compareBy({ it.second }, { it.first.length })).take(count).map { it.first }
}

/** Commands while the draft is one unfinished /word, or project files for the @word at the cursor. */
internal fun suggestions(draft: TextFieldValue, commands: List<SlashCommand>, files: List<String>): Pair<List<SlashCommand>, List<String>> {
    if (draft.text.startsWith("/") && draft.text.none(Char::isWhitespace)) {
        val term = draft.text.drop(1)
        val found = commands.filter { it.name.contains(term, true) }.sortedBy { !it.name.startsWith(term, true) }.take(30)
        return (if (found.singleOrNull()?.name == term) emptyList() else found) to emptyList()
    }
    return emptyList<SlashCommand>() to (mentionAt(draft)?.let { matchFiles(files, it.second) }.orEmpty())
}

/** The message box in Chat. In Terminal, people type to the agent itself. */
@Composable
internal fun AgentComposer(desk: AgentDesk, session: AgentSession, choices: List<AttachChoice>, openTerminal: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val tactile = LocalTactile.current
    val speech = rememberSpeech(desk::insert)
    val dictation = speech?.dictation
    var adding by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val working = session.state == AgentState.Working
    val online = session.online && session.state != AgentState.Ended
    fun send() {
        val opens = desk.draft.text.trim().removePrefix("/").takeIf { desk.draft.text.trimStart().startsWith("/") }?.substringBefore(' ')
            ?.let { name -> desk.commands.any { it.name == name && it.opensTerminal } } == true
        if (tactile) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch { if (desk.send(session.pane) && opens) openTerminal() }
    }
    val mic: @Composable () -> Unit = {
        if (speech != null) ShellyIconButton(speech.start, enabled = online) { ShellIcon(ShellIcons.Mic, "Dictate") }
    }
    val sendButton: @Composable () -> Unit = {
        val empty = desk.draft.text.isBlank() && desk.quotes.isEmpty() && desk.uploads.none { !it.typed }
        if (working && empty) ShellyFilledIconButton({ desk.stop(session.pane) }, enabled = online) { ShellIcon(ShellIcons.Stop, "Stop ${session.kind.label}") }
        else ShellyFilledIconButton(::send, enabled = desk.canSend && online) {
            if (desk.sending) ShellyProgress(Modifier.size(20.dp)) else ShellIcon(ShellIcons.ArrowUpward, if (working) "Queue message" else "Send message")
        }
    }
    Column(Modifier.fillMaxWidth()) {
        DeskProblem(desk)
        if (dictation?.listening != true) Suggestions(desk)
        Surface(Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 10.dp),
            color = ShellColors.Surface, shape = RoundedCornerShape(26.dp), shadowElevation = 4.dp, border = BorderStroke(1.dp, CardBorder)) {
            if (dictation?.listening == true) return@Surface Listening(dictation)
            Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                Attached(desk)
                val hint = if (!online) "Not connected" else if (working) "Queue a message…" else "Message ${session.kind.label}…"
                Row(verticalAlignment = Alignment.Top) {
                    ShellyDraftField(desk.draft, { desk.draft = it }, hint, Modifier.weight(1f))
                    if (desk.draft.text.count { it == '\n' } >= 3 || desk.draft.text.length > 200)
                        ShellyIconButton({ expanded = true }) { ShellIcon(ShellIcons.Fullscreen, "Open large editor", Modifier.size(20.dp)) }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        ShellyIconButton({ adding = true }, enabled = online) { ShellIcon(ShellIcons.Add, "Attach") }
                        AttachMenu(adding, { adding = false }, choices)
                    }
                    ShellyIconButton(openTerminal) { ShellIcon(ShellIcons.Prompt, "Show terminal") }
                    // Takes only what is left, so large text can never push Send off the bar.
                    Box(Modifier.weight(1f)) { modeLabel(session.kind, desk.mode ?: desk.reader?.mode ?: session.report?.payload?.optString("permission_mode")?.ifEmpty { null })?.let { label ->
                        ShellyTextButton({ desk.nextMode(session.pane) }, enabled = online) {
                            Text(label, Modifier.semantics { contentDescription = "Mode: $label. Tap for the next one" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } }
                    mic()
                    sendButton()
                }
            }
        }
    }
    if (expanded) ShellySheet({ expanded = false }) {
        SheetHeader("Message", "Done") { expanded = false }
        ShellyDraftField(desk.draft, { desk.draft = it }, "Message ${session.kind.label}…", Modifier.fillMaxWidth().weight(1f).imePadding().padding(8.dp), maxLines = Int.MAX_VALUE)
    }
}

@Composable
private fun Attached(desk: AgentDesk) {
    if (desk.quotes.isEmpty() && desk.uploads.none { !it.typed }) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (quote in desk.quotes) Chip(quote.label, if (quote.label == "Terminal output") ShellIcons.Terminal else ShellIcons.Code, false) { desk.quotes -= quote }
        for (upload in desk.uploads) if (!upload.typed) Chip(upload.name, ShellIcons.AttachFile, upload.path == null) { desk.uploads -= upload }
    }
}

@Composable
private fun Chip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, loading: Boolean, remove: () -> Unit) {
    Row(Modifier.clip(CircleShape).background(ShellColors.AccentSurface).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (loading) ShellyProgress(Modifier.size(14.dp)) else ShellIcon(ShellIcons.compact(icon), null, Modifier.size(16.dp), ShellColors.Accent)
        Text(label, Modifier.widthIn(max = 190.dp), color = ShellColors.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        ShellyIconButton(remove) { ShellIcon(ShellIcons.Close, "Remove $label", Modifier.size(16.dp)) }
    }
}

/** Commands after "/" and project files after "@". */
@Composable
private fun Suggestions(desk: AgentDesk) {
    val draft = desk.draft
    val mention = mentionAt(draft)
    val (commands, files) = remember(draft.text, draft.selection, desk.commands, desk.projectFiles) { suggestions(draft, desk.commands, desk.projectFiles) }
    if (commands.isEmpty() && files.isEmpty()) return
    Surface(Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 6.dp), color = ShellColors.Surface, shape = CardShape,
        shadowElevation = 4.dp, border = BorderStroke(1.dp, CardBorder)) {
        LazyColumn(Modifier.heightIn(max = 232.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            items(commands) { item ->
                Suggestion("/" + item.name, if (item.opensTerminal) item.detail + " · in Terminal" else item.detail) {
                    desk.draft = TextFieldValue("/${item.name} ", TextRange(item.name.length + 2))
                }
            }
            items(files) { path ->
                Suggestion(path.substringAfterLast('/'), path.substringBeforeLast('/', "")) {
                    val start = mention!!.first
                    val text = draft.text.take(start) + "@$path "
                    desk.draft = TextFieldValue(text + draft.text.drop(draft.selection.end).dropWhile { !it.isWhitespace() }.removePrefix(" "), TextRange(text.length))
                }
            }
        }
    }
}

@Composable
private fun Suggestion(title: String, detail: String, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = choose).heightIn(min = 48.dp).padding(horizontal = CardInset, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
        // The name takes what it needs, up to most of the row. The detail gets the rest.
        Text(title, Modifier.widthIn(max = 220.dp), fontFamily = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        Text(detail, Modifier.weight(1f), color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
    }
}
