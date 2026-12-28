@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.shelly.app.ui.agents

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.shelly.app.data.Snippet
import com.shelly.app.data.agents.AgentState
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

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

private fun fileName(context: Context, uri: Uri) = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull() ?: "file"

/** [compact] is the one-line form above the terminal keys. */
@Composable
internal fun AgentComposer(desk: AgentDesk, session: AgentSession, snippets: List<Snippet>, inTerminal: Boolean, chatAvailable: Boolean,
    switchView: () -> Unit, openTerminal: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val banner = LocalBanner.current
    val haptic = LocalHapticFeedback.current
    val tactile = LocalTactile.current
    val dictation = rememberDictation()
    var adding by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var pickingFile by remember { mutableStateOf(false) }
    var pickingSnippet by remember { mutableStateOf(false) }
    var explainSpeech by remember { mutableStateOf(false) }
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    val working = session.state == AgentState.Working
    val online = session.online && session.state != AgentState.Ended
    fun attach(uri: Uri) = desk.attach(fileName(context, uri)) { checkNotNull(context.contentResolver.openInputStream(uri)) { "Couldn’t open the file." } }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(5)) { it.forEach(::attach) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { it.take(5).forEach(::attach) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = photo?.let(::File)
        photo = null
        if (taken && file != null) desk.attach(file.name, { file.delete() }) { file.inputStream() } else file?.delete()
    }
    fun send() {
        val opens = desk.draft.text.trim().removePrefix("/").takeIf { desk.draft.text.trimStart().startsWith("/") }?.substringBefore(' ')
            ?.let { name -> desk.commands.any { it.name == name && it.opensTerminal } } == true
        if (tactile) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch { if (desk.send(session.pane) && opens) openTerminal() }
    }
    val listen = rememberMicrophone({ banner("Allow the microphone in Android settings to dictate.") }) {
        if (tactile) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        dictation?.start(desk::insert)
    }
    fun dictate() {
        val agreed = runCatching { com.shelly.app.data.storage.note("speech.online") == "yes" }.getOrDefault(false)
        if (dictation?.mayUseNetwork == true && !agreed) explainSpeech = true else listen()
    }
    if (dictation?.fellBack == true) LaunchedEffect(dictation) { dictation.fellBack = false; dictate() }
    dictation?.problem?.let { text -> LaunchedEffect(text) { banner(text); dictation.problem = null } }

    val mic: @Composable () -> Unit = {
        if (dictation != null) ShellyIconButton(::dictate, enabled = online) { ShellIcon(ShellIcons.Mic, "Dictate") }
    }
    val sendButton: @Composable () -> Unit = {
        val empty = desk.draft.text.isBlank() && desk.quotes.isEmpty() && desk.uploads.isEmpty()
        if (working && empty) ShellyFilledIconButton({ desk.stop(session.pane) }, enabled = online) { ShellIcon(ShellIcons.Stop, "Stop ${session.kind.label}") }
        // Menus in the terminal are answered with arrows and Enter. The key bar has the arrows.
        else if (inTerminal && empty) ShellyFilledIconButton({ desk.press(session.pane, "Enter") }, enabled = online) { ShellIcon(ShellIcons.Return, "Press Enter") }
        else ShellyFilledIconButton(::send, enabled = desk.canSend && online) {
            if (desk.sending) ShellyProgress(Modifier.size(20.dp)) else ShellIcon(ShellIcons.ArrowUpward, if (working) "Queue message" else "Send message")
        }
    }
    val attachMenu: @Composable () -> Unit = {
        ShellyMenu(adding, { adding = false }) {
            @Composable fun entry(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit) =
                ShellyMenuItem({ Text(label) }, { adding = false; action() }, leadingIcon = { ShellIcon(icon, null) })
            entry("Photo", ShellIcons.Image) { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            entry("Camera", ShellIcons.Camera) {
                runCatching {
                    val file = File(File(context.cacheDir, "camera").apply { mkdirs() }, "photo-${System.currentTimeMillis()}.jpg")
                    photo = file.path
                    camera.launch(FileProvider.getUriForFile(context, context.packageName + ".files", file))
                }.onFailure { banner("No camera app is available.") }
            }
            entry("File", ShellIcons.AttachFile) { files.launch(arrayOf("*/*")) }
            if (desk.projectFiles.isNotEmpty()) entry("Project file", ShellIcons.FileTree) { pickingFile = true }
            entry("Terminal output", ShellIcons.Terminal) {
                scope.launch {
                    val text = try { desk.link.screen(session.pane, 100) } catch (failure: CancellationException) { throw failure } catch (_: Exception) { "" }
                    if (text.isBlank()) banner("There is no output to attach.") else desk.quotes += AgentDesk.Quote("Terminal output", text.takeLast(12_000))
                }
            }
            if (snippets.isNotEmpty()) entry("Snippet", ShellIcons.Code) { pickingSnippet = true }
        }
    }
    val viewButton: @Composable () -> Unit = {
        if (chatAvailable || !inTerminal) ShellyIconButton(switchView) {
            if (inTerminal) ShellIcon(agentIcon(session.kind), "Show chat", Modifier.size(19.dp)) else ShellIcon(ShellIcons.Prompt, "Show terminal")
        } else Box { // Without a chat to go to, the logo opens what the chat's plus button has.
            ShellyIconButton({ adding = true }, enabled = online) { ShellIcon(agentIcon(session.kind), "Attach", Modifier.size(19.dp)) }
            attachMenu()
        }
    }
    Column(Modifier.fillMaxWidth()) {
        desk.problem?.let { text ->
            Row(Modifier.padding(horizontal = PageGutter).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                // Solid behind the tint, so it stays readable over the terminal.
                Surface(Modifier.weight(1f), color = ShellColors.Surface, shape = CardShape) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusBanner(text, true, Modifier.weight(1f))
                        ShellyIconButton({ desk.problem = null }) { ShellIcon(ShellIcons.Close, "Dismiss") }
                    }
                }
            }
        }
        if (dictation?.listening != true) Suggestions(desk)
        Surface(Modifier.fillMaxWidth().padding(horizontal = if (inTerminal) 6.dp else PageGutter).padding(bottom = if (inTerminal) 4.dp else 10.dp),
            color = ShellColors.Surface, shape = RoundedCornerShape(26.dp), shadowElevation = 4.dp, border = BorderStroke(1.dp, CardBorder)) {
            if (dictation?.listening == true) return@Surface DictationBar(dictation.heard, dictation.level, dictation::cancel) {
                if (tactile) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                dictation.done()
            }
            Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                Attached(desk)
                val hint = if (!online) "Not connected" else if (working) "Queue a message…" else "Message ${session.kind.label}…"
                if (inTerminal) Row(verticalAlignment = Alignment.CenterVertically) {
                    viewButton()
                    ShellyDraftField(desk.draft, { desk.draft = it }, hint, Modifier.weight(1f), maxLines = 3)
                    mic()
                    sendButton()
                } else {
                    Row(verticalAlignment = Alignment.Top) {
                        ShellyDraftField(desk.draft, { desk.draft = it }, hint, Modifier.weight(1f))
                        if (desk.draft.text.count { it == '\n' } >= 3 || desk.draft.text.length > 200)
                            ShellyIconButton({ expanded = true }) { ShellIcon(ShellIcons.Fullscreen, "Open large editor", Modifier.size(20.dp)) }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            ShellyIconButton({ adding = true }, enabled = online) { ShellIcon(ShellIcons.Add, "Attach") }
                            attachMenu()
                        }
                        viewButton()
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
    }
    if (expanded) ShellySheet({ expanded = false }) {
        SheetHeader("Message", "Done") { expanded = false }
        ShellyDraftField(desk.draft, { desk.draft = it }, "Message ${session.kind.label}…", Modifier.fillMaxWidth().weight(1f).imePadding().padding(8.dp), maxLines = Int.MAX_VALUE)
    }
    if (pickingFile) ShellyTextPicker("Project file", "Search files", desk.projectFiles.take(5_000), { it }, { it.substringAfterLast('/') }, { it }, { pickingFile = false },
        { pickingFile = false; desk.insert("@$it ") })
    if (pickingSnippet) ShellyTextPicker("Insert a snippet", "Search snippets", snippets, { it.id }, { it.title }, { it.command }, { pickingSnippet = false },
        { pickingSnippet = false; desk.insert(it.command) })
    if (explainSpeech) ShellyConfirmation("Dictate with your phone’s speech service?",
        "This phone doesn’t offer on-device recognition to Shelly. Its speech service may process what you say online. Shelly doesn’t record or keep audio.",
        { explainSpeech = false }, "Continue") {
        runCatching { com.shelly.app.data.storage.note("speech.online", "yes") }
        listen()
    }
}

@Composable
private fun Attached(desk: AgentDesk) {
    if (desk.quotes.isEmpty() && desk.uploads.isEmpty()) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (quote in desk.quotes) Chip(quote.label, if (quote.label == "Terminal output") ShellIcons.Terminal else ShellIcons.Code, false) { desk.quotes -= quote }
        for (upload in desk.uploads) Chip(upload.name, ShellIcons.AttachFile, upload.path == null) { desk.uploads -= upload }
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
