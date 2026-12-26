package com.shelly.app.ui.ai

import com.shelly.app.ui.design.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Snippet
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
internal fun LibraryAssistant(vm: AssistantViewModel, onSettings: () -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
            WorkspaceBack(onBack)
            AssistantHeading(vm.forHost(vm.monitorHost).let { it.model + " · " + it.endpoint.substringAfter("://").substringBefore("/") })
            ShellyIconButton(onSettings) { ShellIcon(ShellIcons.Tune, "Assistant settings") }
        }
        HorizontalDivider(color = CardBorder)
        ConstrainedContent {
            Chat(vm.libraryChat(),outputReview=vm.review)
        }
    }
}

@Composable
private fun RowScope.AssistantHeading(subtitle: String) {
    Column(Modifier.weight(1f)) {
        Text("AI Assistant", style = MaterialTheme.typography.titleMedium)
        Text(subtitle, color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall)
    }
}

internal typealias ReadOutput = (selected: Boolean, receive: (String) -> Unit) -> Unit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TerminalAssistant(
    chat: Conversation, model: String, host: String, readOutput: ReadOutput,
    insert: ((String) -> Boolean)?, onRun: ((String) -> Boolean)?,
    outputReview: MutableState<String?>, onClose: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ShellySheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ShellColors.Ink, dragHandle = null) {
        Column(Modifier.fillMaxWidth().imePadding().fillMaxHeight(if (expanded) .97f else .76f)) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)
                .size(36.dp, 4.dp).background(ShellColors.Outline, CircleShape))
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).heightIn(min = 60.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ShellIcon(ShellIcons.AutoAwesome, null, tint = ShellColors.Accent)
                Spacer(Modifier.width(12.dp))
                AssistantHeading("$host · $model")
                ShellyIconButton({ expanded = !expanded }) {
                    ShellIcon(if (expanded) ShellIcons.FullscreenExit else ShellIcons.Fullscreen,
                        if (expanded) "Collapse assistant" else "Expand assistant")
                }
                ShellyIconButton(onClose) { ShellIcon(ShellIcons.Close, "Close assistant") }
            }
            HorizontalDivider(color = CardBorder)
            Chat(chat, host, readOutput, insert, onRun, outputReview)
        }
    }
}

@Composable
internal fun Chat(
    chat: Conversation, host: String? = null, readOutput: ReadOutput? = null, insert: ((String) -> Boolean)? = null,
    onRun: ((String) -> Boolean)? = null,
    outputReview: MutableState<String?> = remember { mutableStateOf(null) },
) {
    val banner = LocalBanner.current
    val focus = LocalFocusManager.current
    val state = rememberLazyListState()
    var inspect by remember(chat, chat.generation) { mutableStateOf<Boolean?>(null) }
    var showAttach by remember { mutableStateOf(false) }
    var preview by outputReview
    var sample by remember(chat, chat.generation) { mutableStateOf(false) }
    var saving by remember { mutableStateOf<String?>(null) }
    var review by remember { mutableStateOf<String?>(null) }
    var clear by remember { mutableStateOf(false) }
    fun notify(message: String) = banner(message)
    inspect?.let { retry ->
        ContextInspector(chat, retry) { inspect = null }
        return
    }
    preview?.let { text ->
        fun dismiss() { focus.clearFocus(); preview = null; sample = false }
        OutputReview(text, chat.attachment.isNotEmpty(),
            onDismiss = ::dismiss,
            onAttach = { safe ->
                if (sample && chat.draft.isBlank()) {
                    chat.mode = AssistantMode.Diagnose
                    chat.draft = "Why did this sample backup fail?"
                }
                chat.attachment = safe
                chat.touched()
                dismiss()
            },
            onRemove = { chat.attachment = ""; dismiss() })
        return
    }
    val size = chat.turns.size
    LaunchedEffect(size, chat.busy) { if (size > 0) state.scrollToItem(size - 1) }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = state,
            contentPadding = PaddingValues(horizontal = PageGutter, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (size == 0) item {
                Welcome(chat) {
                    sample = true
                    preview = reviewedOutput(ExampleOutput)
                }
            }
            items(size) { index ->
                val turn = chat.turns[index]
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.align(Alignment.End).widthIn(max = 460.dp)
                        .background(ShellColors.Accent, androidx.compose.foundation.shape.RoundedCornerShape(21.dp, 21.dp, 6.dp, 21.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)) {
                        SelectionContainer { Text(turn.question, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimary) }
                        if (turn.attachment.isNotEmpty()) Text("Terminal output attached",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary)
                    }
                    if (turn.answer.isNotEmpty()) {
                        ReplyHeading(turn, ::notify)
                        Answer(turn.answer, turn.complete, { saving = it },
                            onInsert = if (insert != null) ({ code -> review = code }) else null,
                            onRun = onRun?.let { submit ->
                                { code -> if (!submit(code)) notify("Could not send the command. Check the active terminal.") }
                            },
                            notify = ::notify)
                    }
                    if (index == size - 1 && chat.busy) {
                        if (turn.answer.isEmpty()) Text("Waiting for the model…",
                            style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
                        ShellyProgress(Modifier.fillMaxWidth())
                    }
                    if (index == size - 1 && !chat.busy) {
                        chat.error?.let { StatusBanner(it, failed = true) }
                        if (turn.complete) FollowUps(chat, turn.mode)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            ShellyTextButton({ focus.clearFocus(); inspect = true }) {
                                ShellIcon(ShellIcons.compact(ShellIcons.Refresh), null, Modifier.size(18.dp))
                                Text(if (turn.complete) " Regenerate" else " Retry")
                            }
                            ShellyTextButton({ clear = true }) { Text("Clear chat") }
                        }
                    }
                }
            }
        }
        Composer(chat,
            attach = if (readOutput == null) null else ({ showAttach = true }),
            reviewAttachment = { preview = chat.attachment },
            inspect = { focus.clearFocus(); inspect = false },
            send = {
                focus.clearFocus()
                val request = chat.preview()
                if (request.maskedContent || request.shortened) inspect = false
                else chat.submit(request)
            },
        )
    }
    if (clear) ShellyAlert(presentation = Presentation.Destructive, onDismissRequest = { clear = false }, title = { Text("Clear this chat?") },
        confirmButton = { ShellyTextButton({ chat.clear(); clear = false }) { Text("Clear") } },
        dismissButton = { ShellyTextButton({ clear = false }) { Text("Cancel") } })
    if (showAttach && readOutput != null) ShellyAlert(presentation = Presentation.Action,
        onDismissRequest = { showAttach = false },
        title = { Text("Attach terminal output") },
        text = {
            Column {
                Text("Choose what to review before sending.", color = ShellColors.TextLo)
                Spacer(Modifier.height(12.dp))
                for (selected in listOf(true, false)) {
                    ShellyMenuItem(
                        text = { Text(if (selected) "Selected text" else "Visible output") },
                        leadingIcon = { ShellIcon(if (selected) ShellIcons.TextFields else ShellIcons.Terminal, null) },
                        onClick = {
                            showAttach = false
                            readOutput(selected) { text ->
                                if (text.isBlank()) notify(if (selected) "Select text in the terminal first." else "No visible output.")
                                else preview = reviewedOutput(text)
                            }
                        },
                    )
                }
            }
        },
        confirmButton = { ShellyTextButton({ showAttach = false }) { Text("Cancel") } },
    )
    review?.let { code ->
        ShellyAlert(presentation = Presentation.Action, ownsScroll = true, onDismissRequest = { review = null }, title = { Text("Insert into $host?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Check the command and the active prompt. Shelly will paste the text without pressing Enter.")
                    SelectionContainer { Text(code, fontFamily = Mono) }
                }
            },
            confirmButton = {
                ShellyTextButton({
                    review = null
                    if (canInsert(code) && insert?.invoke(code) != true) notify("Terminal unavailable.")
                }, enabled = insert != null && canInsert(code)) { Text("Insert command") }
            }, dismissButton = { ShellyTextButton({ review = null }) { Text("Cancel") } })
    }
    saving?.let { code -> SaveAnswer(code, { saving = null }) { notify("Snippet saved") } }
}

@Composable
private fun SaveAnswer(code: String, close: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    ShellyAlert(presentation = Presentation.Form, ownsScroll = true, onDismissRequest = { if (!busy) close() }, title = { Text("Save as snippet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ShellTextField(title, { title = it.take(80) }, "Name", enabled = !busy)
                Text(code, Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()), fontFamily = Mono)
                if (failed) Text("Could not save snippet.", color = ShellColors.Danger)
            }
        }, confirmButton = {
            ShellyTextButton({
                busy = true
                scope.launch {
                    try {
                        ServiceLocator.repo.saveSnippet(Snippet(UUID.randomUUID().toString(), title.trim(), code))
                        onSaved()
                        close()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failed = true
                        busy = false
                    }
                }
            }, enabled = !busy && title.isNotBlank()) { Text("Save") }
        }, dismissButton = { ShellyTextButton(close, enabled = !busy) { Text("Cancel") } })
}
