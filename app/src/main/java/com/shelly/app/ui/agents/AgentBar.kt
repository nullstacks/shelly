package com.shelly.app.ui.agents

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.shelly.app.data.Snippet
import com.shelly.app.data.agents.AgentState
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.terminal.DockIcon
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

/** One thing that can be added to a message, or typed into the terminal. */
internal class AttachChoice(val label: String, val icon: ImageVector, val pick: () -> Unit)

private fun fileName(context: Context, uri: Uri) = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull() ?: "file"

/** What can be attached. The agent already sees its own screen, so only Chat offers the terminal's output. */
@Composable
internal fun rememberAttach(desk: AgentDesk, session: AgentSession, snippets: List<Snippet>, inTerminal: Boolean): List<AttachChoice> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val banner = LocalBanner.current
    var pickingFile by remember { mutableStateOf(false) }
    var pickingSnippet by remember { mutableStateOf(false) }
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    fun attach(uri: Uri) = desk.attach(fileName(context, uri)) { checkNotNull(context.contentResolver.openInputStream(uri)) { "Couldn’t open the file." } }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(5)) { it.forEach(::attach) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { it.take(5).forEach(::attach) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = photo?.let(::File)
        photo = null
        if (taken && file != null) desk.attach(file.name, { file.delete() }) { file.inputStream() } else file?.delete()
    }
    if (pickingFile) ShellyTextPicker("Project file", "Search files", desk.projectFiles.take(5_000), { it }, { it.substringAfterLast('/') }, { it }, { pickingFile = false },
        { pickingFile = false; desk.insert("@$it ") })
    if (pickingSnippet) ShellyTextPicker("Insert a snippet", "Search snippets", snippets, { it.id }, { it.title }, { it.command }, { pickingSnippet = false },
        { pickingSnippet = false; desk.insert(it.command) })
    return buildList {
        add(AttachChoice("Photo", ShellIcons.Image) { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
        add(AttachChoice("Camera", ShellIcons.Camera) {
            runCatching {
                val file = File(File(context.cacheDir, "camera").apply { mkdirs() }, "photo-${System.currentTimeMillis()}.jpg")
                photo = file.path
                camera.launch(FileProvider.getUriForFile(context, context.packageName + ".files", file))
            }.onFailure { banner("No camera app is available.") }
        })
        add(AttachChoice("File", ShellIcons.AttachFile) { files.launch(arrayOf("*/*")) })
        if (desk.projectFiles.isNotEmpty()) add(AttachChoice("Project file", ShellIcons.FileTree) { pickingFile = true })
        if (!inTerminal) add(AttachChoice("Terminal output", ShellIcons.Terminal) {
            scope.launch {
                val text = try { desk.link.screen(session.pane, 100) } catch (failure: CancellationException) { throw failure } catch (_: Exception) { "" }
                if (text.isBlank()) banner("There is no output to attach.") else desk.quotes += AgentDesk.Quote("Terminal output", text.takeLast(12_000))
            }
        })
        if (snippets.isNotEmpty()) add(AttachChoice("Snippet", ShellIcons.Code) { pickingSnippet = true })
    }
}

@Composable
internal fun AttachMenu(open: Boolean, close: () -> Unit, choices: List<AttachChoice>) = ShellyMenu(open, close) {
    for (choice in choices) ShellyMenuItem({ Text(choice.label) }, { close(); choice.pick() }, leadingIcon = { ShellIcon(choice.icon, null) })
}

/** Dictation, with the questions it may have to ask first. [busy] while it asks or listens. Null on a phone without speech recognition. */
internal class Speech(val dictation: Dictation, val busy: Boolean, val start: () -> Unit)

@Composable
internal fun rememberSpeech(deliver: (String) -> Unit): Speech? {
    val banner = LocalBanner.current
    val haptic = LocalHapticFeedback.current
    val tactile = LocalTactile.current
    val dictation = rememberDictation() ?: return null
    var explain by remember { mutableStateOf(false) }
    val listen = rememberMicrophone({ banner("Allow the microphone in Android settings to dictate.") }) {
        if (tactile) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        dictation.start(deliver)
    }
    fun dictate() {
        val agreed = runCatching { com.shelly.app.data.storage.note("speech.online") == "yes" }.getOrDefault(false)
        if (dictation.mayUseNetwork && !agreed) explain = true else listen()
    }
    if (dictation.fellBack) LaunchedEffect(dictation) { dictation.fellBack = false; dictate() }
    dictation.problem?.let { text -> LaunchedEffect(text) { banner(text); dictation.problem = null } }
    if (explain) ShellyConfirmation("Dictate with your phone’s speech service?",
        "This phone doesn’t offer on-device recognition to Shelly. Its speech service may process what you say online. Shelly doesn’t record or keep audio.",
        { explain = false }, "Continue") {
        runCatching { com.shelly.app.data.storage.note("speech.online", "yes") }
        listen()
    }
    return Speech(dictation, explain || dictation.listening, ::dictate)
}

@Composable
internal fun Listening(dictation: Dictation, slim: Boolean = false) {
    val haptic = LocalHapticFeedback.current
    val tactile = LocalTactile.current
    DictationBar(dictation.heard, dictation.level, dictation::cancel, slim) {
        if (tactile) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        dictation.done()
    }
}

@Composable
internal fun DeskProblem(desk: AgentDesk) {
    val text = desk.problem ?: return
    // Solid behind the tint, so it stays readable over the terminal.
    Surface(Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 6.dp), color = ShellColors.Surface, shape = CardShape) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusBanner(text, true, Modifier.weight(1f))
            ShellyIconButton({ desk.problem = null }) { ShellIcon(ShellIcons.Close, "Dismiss") }
        }
    }
}

/** What stands above the keys: a problem, or the files on their way to the host. */
@Composable
internal fun AgentBarNotes(desk: AgentDesk) {
    DeskProblem(desk)
    val waiting = desk.uploads.filter { it.typed }
    if (waiting.isEmpty()) return
    SurfaceCard(Modifier.padding(horizontal = 6.dp).padding(bottom = 6.dp)) {
        Row(Modifier.padding(start = CardInset, end = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
            ShellyProgress(Modifier.size(16.dp))
            Text(if (waiting.size == 1) "Uploading ${waiting[0].name}…" else "Uploading ${waiting.size} files…", Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp),
                maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
            ShellyIconButton({ desk.uploads.removeAll { it.typed } }) { ShellIcon(ShellIcons.Close, "Cancel upload", Modifier.size(18.dp)) }
        }
    }
}

/** The start of the bar. With a chat the logo goes there. Without one it opens what can be attached. */
@Composable
internal fun AgentBarStart(session: AgentSession, showChat: (() -> Unit)?, choices: List<AttachChoice>) {
    var adding by remember { mutableStateOf(false) }
    Box {
        DockIcon(agentIcon(session.kind), if (showChat != null) "Show chat" else "Attach", showChat ?: { adding = true }, tint = ShellColors.Accent,
            enabled = showChat != null || session.online)
        AttachMenu(adding, { adding = false }, choices)
    }
}

/** The end of the bar. [enter] goes the same way as typed text, so it can't overtake it. The keyboard has its own Enter for while the agent works. */
@Composable
internal fun AgentBarEnd(session: AgentSession, dictate: (() -> Unit)?, keyboard: @Composable () -> Unit, stop: () -> Unit, enter: () -> Unit) {
    val online = session.online && session.state != AgentState.Ended
    if (dictate != null) DockIcon(ShellIcons.Mic, "Dictate", dictate, tint = ShellColors.Accent, enabled = online)
    keyboard()
    // As large as the other buttons, so it doesn't make the bar taller.
    val fit = Modifier.padding(horizontal = 2.dp).size(34.dp)
    if (session.state == AgentState.Working) ShellyFilledIconButton(stop, fit, enabled = online) { ShellIcon(ShellIcons.Stop, "Stop ${session.kind.label}", Modifier.size(18.dp)) }
    else ShellyFilledIconButton(enter, fit, enabled = online) { ShellIcon(ShellIcons.Return, "Press Enter", Modifier.size(18.dp)) }
}

/** The bar while listening. */
@Composable
internal fun AgentBarListening(dictation: Dictation) = Surface(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp), color = ShellColors.Surface,
    shape = com.shelly.app.ui.terminal.TerminalBarShape, border = BorderStroke(1.dp, CardBorder)) { Listening(dictation, slim = true) }
