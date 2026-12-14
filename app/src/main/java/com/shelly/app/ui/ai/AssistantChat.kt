package com.shelly.app.ui.ai

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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

private data class Prompt(val label: String, val icon: ImageVector, val prefix: String)
private val prompts = listOf(
    Prompt("Get a command", ShellIcons.Terminal, "Give me a shell command to "),
    Prompt("Explain command", ShellIcons.School, "Explain this command and its flags:\n"),
    Prompt("Fix an error", ShellIcons.BugReport, "Help me diagnose this error:\n"),
    Prompt("Analyze output", ShellIcons.Analytics, "What does this terminal output mean?\n"),
    Prompt("Write a script", ShellIcons.DataObject, "Write a shell script to "),
    Prompt("Improve command", ShellIcons.AutoFixHigh, "Suggest a simpler or safer version of this command:\n"),
)

@Composable
internal fun LibraryAssistant(vm: AssistantViewModel, onSettings: () -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
            WorkspaceBack(onBack)
            AssistantHeading(vm.forHost(vm.monitorHost).let{it.model+" · "+it.endpoint})
            IconButton(onSettings) { Icon(ShellIcons.Tune, "Assistant settings") }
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
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ShellColors.Ink, dragHandle = null) {
        Column(Modifier.fillMaxWidth().imePadding().fillMaxHeight(if (expanded) .97f else .76f)) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)
                .size(36.dp, 4.dp).background(ShellColors.Outline, CircleShape))
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).heightIn(min = 60.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(ShellIcons.AutoAwesome, null, tint = ShellColors.Accent)
                Spacer(Modifier.width(12.dp))
                AssistantHeading("$host · $model")
                IconButton({ expanded = !expanded }) {
                    Icon(if (expanded) ShellIcons.FullscreenExit else ShellIcons.Fullscreen,
                        if (expanded) "Collapse assistant" else "Expand assistant")
                }
                IconButton(onClose) { Icon(ShellIcons.Close, "Close assistant") }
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
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val state = rememberLazyListState()
    var showAttach by remember { mutableStateOf(false) }
    var preview by outputReview
    var saving by remember { mutableStateOf<String?>(null) }
    var review by remember { mutableStateOf<String?>(null) }
    var clear by remember { mutableStateOf(false) }
    fun notify(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    preview?.let { text ->
        fun dismiss() {
            focus.clearFocus()
            preview = null
        }
        BackHandler { dismiss() }
        Column(Modifier.fillMaxSize().padding(horizontal = PageGutter, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Review output", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (chat.attachment.isNotEmpty()) {
                    IconButton({ chat.attachment = ""; dismiss() }) {
                        Icon(ShellIcons.DeleteOutline, "Remove attachment", tint = ShellColors.Danger)
                    }
                }
            }
            if(masked(text)!=text)TextButton({preview=masked(text)}){Text("Hide possible secrets")}
            Text("Remove secrets before attaching. Your provider receives this text when you send the question.",
                style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
            OutlinedTextField(
                text, { preview = it.take(12000) }, Modifier.fillMaxWidth().weight(1f),
                shape = ControlShape, textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(::dismiss) { Text("Cancel") }
                Button({ chat.attachment = text; dismiss() }, enabled = text.isNotBlank()) { Text("Attach") }
            }
        }
        return
    }
    val size = chat.turns.size
    LaunchedEffect(size) { if (size > 0) state.scrollToItem(size - 1) }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = state,
            contentPadding = PaddingValues(horizontal = PageGutter, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (size == 0) item {
                Suggestions { prefix ->
                    val previous = prompts.firstOrNull { chat.draft.startsWith(it.prefix) }
                    chat.draft = (prefix + chat.draft.removePrefix(previous?.prefix.orEmpty())).take(16000)
                }
            }
            items(size) { index ->
                val turn = chat.turns[index]
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.align(Alignment.End).background(ShellColors.AccentSurface, CardShape)
                        .padding(horizontal = 14.dp, vertical = 10.dp)) {
                        SelectionContainer { Text(turn.question, style = MaterialTheme.typography.bodyLarge) }
                        if (turn.attachment.isNotEmpty()) Text("Terminal output attached",
                            style = MaterialTheme.typography.labelMedium, color = ShellColors.Accent)
                    }
                    if (turn.answer.isNotEmpty()) {
                        Answer(turn.answer, turn.complete, { saving = it },
                            onInsert = if (insert != null) ({ code -> review = code }) else null,
                            onRun = onRun?.let { submit ->
                                { code -> if (!submit(code)) notify("Could not send the command. Check the active terminal.") }
                            },
                            notify = ::notify)
                    }
                    if (index == size - 1 && chat.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (index == size - 1 && !chat.busy) {
                        chat.error?.let { StatusBanner(it, failed = true) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(chat::retry) {
                                Icon(ShellIcons.Refresh, null, Modifier.size(18.dp))
                                Text(if (turn.complete) " Regenerate" else " Retry")
                            }
                            TextButton({ clear = true }) { Text("Clear chat") }
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 10.dp)) {
            if (chat.attachment.isNotEmpty()) {
                InputChip(selected = true, onClick = { preview = chat.attachment },
                    label = { Text("Review attached output") }, leadingIcon = { Icon(ShellIcons.AttachFile, null) })
            }
            if(masked(chat.draft)!=chat.draft) TextButton({chat.draft=masked(chat.draft)}){Text("Mask possible secrets")}
            OutlinedTextField(chat.draft, { chat.touched();chat.draft = it.take(16000) },
                modifier = Modifier.fillMaxWidth(), shape = CardShape, maxLines = 5,
                placeholder = { Text("Ask a question…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = if (readOutput == null) null else ({
                    IconButton({ showAttach = true }) { Icon(ShellIcons.Add, "Attach terminal output") }
                }),
                trailingIcon = {
                    if (chat.busy) FilledTonalIconButton(chat::stop) { Icon(Icons.Rounded.Stop, "Stop response") }
                    else FilledIconButton({ focus.clearFocus(); chat.send() }, enabled = chat.draft.isNotBlank()) {
                        Icon(ShellIcons.ArrowUpward, "Send question")
                    }
                })
        }
    }
    if (clear) AlertDialog(onDismissRequest = { clear = false }, title = { Text("Clear this chat?") },
        confirmButton = { TextButton({ chat.clear(); clear = false }) { Text("Clear") } },
        dismissButton = { TextButton({ clear = false }) { Text("Cancel") } })
    if (showAttach && readOutput != null) AlertDialog(
        onDismissRequest = { showAttach = false },
        title = { Text("Attach terminal output") },
        text = {
            Column {
                Text("Choose what to review before sending.", color = ShellColors.TextLo)
                Spacer(Modifier.height(12.dp))
                for (selected in listOf(true, false)) {
                    DropdownMenuItem(
                        text = { Text(if (selected) "Selected text" else "Visible output") },
                        leadingIcon = { Icon(if (selected) ShellIcons.TextFields else ShellIcons.Terminal, null) },
                        onClick = {
                            showAttach = false
                            readOutput(selected) { text ->
                                if (text.isBlank()) notify(if (selected) "Select text in the terminal first." else "No visible output.")
                                else preview = text
                            }
                        },
                    )
                }
            }
        },
        confirmButton = { TextButton({ showAttach = false }) { Text("Cancel") } },
    )
    review?.let { code ->
        AlertDialog(onDismissRequest = { review = null }, title = { Text("Insert into $host?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Check the command and the active prompt. Shelly will paste the text without pressing Enter.")
                    SelectionContainer { Text(code, fontFamily = Mono) }
                }
            },
            confirmButton = {
                TextButton({
                    review = null
                    if (canInsert(code) && insert?.invoke(code) != true) notify("Terminal unavailable.")
                }, enabled = insert != null && canInsert(code)) { Text("Insert command") }
            }, dismissButton = { TextButton({ review = null }) { Text("Cancel") } })
    }
    saving?.let { code -> SaveAnswer(code, { saving = null }) { notify("Snippet saved") } }
}

@Composable
private fun Suggestions(onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(4.dp))
        Box(Modifier.size(56.dp).background(ShellColors.AccentSurface, CircleShape), contentAlignment = Alignment.Center) {
            Icon(ShellIcons.AutoAwesome, null, Modifier.size(28.dp), tint = ShellColors.Accent)
        }
        Text("How can I help?", style = MaterialTheme.typography.headlineSmall)
        prompts.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { prompt ->
                    Surface({ onPick(prompt.prefix) }, Modifier.weight(1f).fillMaxHeight(), shape = ControlShape,
                        color = ShellColors.Surface) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            IconTile(prompt.icon, when (prompt.icon) {
                                ShellIcons.Terminal, ShellIcons.Analytics -> ShellColors.Online
                                ShellIcons.School, ShellIcons.DataObject -> ShellColors.Sky
                                else -> ShellColors.Accent
                            }, 36.dp)
                            Text(prompt.label, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
        Text("Your provider receives this chat and any output you attach. Check commands before using them.",
            color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SaveAnswer(code: String, close: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text("Save as snippet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ShellTextField(title, { title = it.take(80) }, "Name", enabled = !busy)
                Text(code, Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()), fontFamily = Mono)
                if (failed) Text("Could not save snippet.", color = ShellColors.Danger)
            }
        }, confirmButton = {
            TextButton({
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
        }, dismissButton = { TextButton(close, enabled = !busy) { Text("Cancel") } })
}
