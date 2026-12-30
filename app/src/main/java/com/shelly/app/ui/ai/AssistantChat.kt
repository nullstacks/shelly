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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Host
import com.shelly.app.data.Snippet
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.ai.agent.*
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
internal fun LibraryAssistant(vm: AssistantViewModel, hosts: List<Host>, onSettings: () -> Unit, onBack: () -> Unit) {
    var picking by remember { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(false) }
    val host = hosts.firstOrNull { it.id == vm.monitorHost }
    // Changing the host changes the conversation, so read it once per composition.
    val chat = vm.libraryChat()
    if (history) {
        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) { ChatHistory(vm, null) { history = false } }
        return
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = PageGutter - 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WorkspaceBack(onBack)
            AssistantHeading(listOfNotNull(host?.label, vm.forHost(vm.monitorHost).model).joinToString(" · "))
            ShellyFloatingBar { ChatActions(vm, null, { history = true }, onSettings) }
        }
        ConstrainedContent {
            key(chat) {
                Chat(chat, outputReview = vm.review,
                    pickHost = if (vm.config.agent && hosts.isNotEmpty()) ({ picking = true }) else null, switchMode = { vm.switchMode(null, it) })
            }
        }
    }
    val allowed = remember(hosts, vm.config, picking) { hosts.filter { vm.forHost(it.id).let { c -> c.enabled && c.agent } } }
    if (picking) ShellyHostPicker(allowed, vm.monitorHost, { picking = false }, "Where should the agent work?") {
        picking = false
        val draft = chat.draft
        vm.monitorHost = it.id
        vm.libraryChat().apply { if (empty) agentOn = agent != null; if (this.draft.isBlank()) this.draft = draft }
    }
}

@Composable
private fun RowScope.AssistantHeading(subtitle: String) {
    Column(Modifier.weight(1f)) {
        Text("AI Assistant", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall)
    }
}

internal typealias ReadOutput = (selected: Boolean, receive: (String) -> Unit) -> Unit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TerminalAssistant(
    vm: AssistantViewModel, tab: com.shelly.app.ui.terminal.TerminalTab, model: String, host: String, readOutput: ReadOutput,
    insert: ((String) -> Boolean)?, onRun: ((String) -> Boolean)?,
    outputReview: MutableState<String?>, onClose: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    val chat = vm.conversation(tab)
    ShellySheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ShellColors.Ink, dragHandle = null) {
        Column(Modifier.fillMaxWidth().imePadding().fillMaxHeight(if (expanded) .97f else .76f)) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)
                .size(36.dp, 4.dp).background(ShellColors.Outline, CircleShape))
            if (history) { ChatHistory(vm, tab) { history = false }; return@Column }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically) {
                AssistantHeading("$host · $model")
                ChatActions(vm, tab, { history = true }) {
                    ShellyIconButton({ expanded = !expanded }) {
                        ShellIcon(if (expanded) ShellIcons.FullscreenExit else ShellIcons.Fullscreen,
                            if (expanded) "Collapse assistant" else "Expand assistant")
                    }
                }
                ShellyIconButton(onClose) { ShellIcon(ShellIcons.Close, "Close assistant") }
            }
            HorizontalDivider(color = CardBorder)
            key(chat) { Chat(chat, host, readOutput, insert, onRun, outputReview, switchMode = { vm.switchMode(tab, it) }) }
        }
    }
}

@Composable
internal fun Chat(
    chat: Conversation, host: String? = null, readOutput: ReadOutput? = null, insert: ((String) -> Boolean)? = null,
    onRun: ((String) -> Boolean)? = null,
    outputReview: MutableState<String?> = remember { mutableStateOf(null) },
    pickHost: (() -> Unit)? = null,
    switchMode: (Boolean) -> Unit = { chat.agentOn = it; chat.touched() },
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
                    chat.draft = "Why did this sample backup fail?"
                }
                chat.attachment = safe
                chat.touched()
                dismiss()
            },
            onRemove = { chat.attachment = ""; dismiss() })
        return
    }
    val agent = chat.agent?.takeIf { chat.agentOn }
    val scope = rememberCoroutineScope()
    val size = if (agent != null) agent.items.size else chat.turns.size
    // Follow new text only while the person is at the end.
    var follow by remember(chat, chat.agentOn) { mutableStateOf(true) }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress to state.canScrollForward }.collect { (moving, more) -> if (moving) follow = !more }
    }
    // Close to the end, the button would only cover the reply's own actions.
    val margin = with(androidx.compose.ui.platform.LocalDensity.current) { 160.dp.roundToPx() }
    val far by remember(state, margin) {
        derivedStateOf {
            val end = state.layoutInfo.visibleItemsInfo.lastOrNull()
            end != null && (end.index < state.layoutInfo.totalItemsCount - 1 || end.offset + end.size - state.layoutInfo.viewportEndOffset > margin)
        }
    }
    val last = chat.turns.lastOrNull()
    val growing = if (agent != null) agent.items.lastOrNull() else last?.takeIf { !it.complete }?.answer?.length
    LaunchedEffect(chat, chat.agentOn, size, growing, agent?.busy, agent?.approval) {
        val count = state.layoutInfo.totalItemsCount
        if (size == 0 || !follow || count == 0) return@LaunchedEffect
        // A reply that arrives all at once is read from its start.
        if (agent == null && last?.complete == true) state.scrollToItem((size - 1).coerceAtMost(count - 1))
        else state.scrollToItem(count - 1, 1_000_000)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val full = maxHeight
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize(), state = state,
                contentPadding = PaddingValues(horizontal = PageGutter, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (size == 0) item {
                    Welcome(chat) {
                        sample = true
                        preview = reviewedOutput(ExampleOutput)
                    }
                }
                if (agent != null) {
                    val blocks = agentBlocks(agent.items)
                    items(blocks.size, key = { blocks[it].index }) { position ->
                        val block = blocks[position]
                        when (val item = block.item) {
                            is AgentItem.Question -> QuestionBubble(item.text, item.attached)
                            is AgentItem.Reply -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Answer(item.text, !agent.busy || position < blocks.lastIndex, { saving = it },
                                    onInsert = if (insert != null) ({ code -> review = code }) else null, onRun = null, notify = ::notify)
                                val ended = position == blocks.lastIndex || blocks[position + 1].item is AgentItem.Question
                                if (ended && !(agent.busy && position == blocks.lastIndex)) ReplyActions(Exchange("", "", item.text, true), null, ::notify)
                            }
                            else -> AgentSteps(block, agent.busy && position == blocks.lastIndex) { index ->
                                scope.launch { notify(agent.revert(index)) }
                            }
                        }
                    }
                    if (!agent.busy && agent.error != null) item(key = "end") {
                        Column {
                            StatusBanner(agent.error.orEmpty(), failed = true)
                            if (agent.canContinue && chat.locked == null) ShellyTextButton(agent::resume) { Text("Continue") }
                        }
                    }
                } else items(size) { index ->
                    val turn = chat.turns[index]
                    val latest = index == size - 1
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuestionBubble(turn.question, turn.attachment.isNotEmpty() || turn.attached)
                        if (turn.answer.isNotEmpty()) {
                            Answer(turn.answer, turn.complete, { saving = it },
                                onInsert = if (insert != null) ({ code -> review = code }) else null,
                                onRun = onRun?.let { submit ->
                                    { code -> if (!submit(code)) notify("Could not send the command. Check the active terminal.") }
                                },
                                notify = ::notify)
                        }
                        if (latest && chat.busy) {
                            if (turn.answer.isEmpty()) Text("Waiting for the model…",
                                style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
                            ShellyProgress(Modifier.fillMaxWidth())
                        }
                        if (latest && !chat.busy) chat.error?.let { StatusBanner(it, failed = true) }
                        if (turn.complete || (latest && !chat.busy)) ReplyActions(turn,
                            if (latest && !chat.busy && chat.locked == null && (!turn.attached || turn.attachment.isNotEmpty())) ({ focus.clearFocus(); inspect = true }) else null, ::notify)
                        if (latest && !chat.busy && turn.complete && chat.locked == null) FollowUps(chat)
                    }
                }
            }
            if (!follow && far && size > 0) Surface(
                { follow = true; scope.launch { state.scrollToItem(state.layoutInfo.totalItemsCount - 1, 1_000_000) } },
                Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), shape = CircleShape, color = ShellColors.Surface,
                shadowElevation = 4.dp, border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
            ) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    ShellIcon(ShellIcons.KeyboardArrowDown, "Jump to latest", tint = ShellColors.Accent)
                }
            }
        }
        val request = agent?.approval
        if (request != null) ApprovalCard(request, full * .72f, agent::stop)
        else if (chat.locked != null) Text(chat.locked, Modifier.fillMaxWidth().padding(horizontal = PageGutter + CardInset, vertical = 16.dp),
            color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
        else {
            chat.notice?.let { Text(it, Modifier.fillMaxWidth().padding(horizontal = PageGutter + CardInset, vertical = 6.dp),
                color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall) }
            if (agent?.busy == true) AgentStatus(agent)
            Composer(chat,
                attach = if (readOutput == null) null else ({ showAttach = true }),
                reviewAttachment = { preview = chat.attachment },
                inspect = { focus.clearFocus(); inspect = false },
                send = {
                    focus.clearFocus()
                    follow = true
                    if (agent != null) chat.sendToAgent() else {
                        val question = chat.preview()
                        if (question.maskedContent || question.shortened) inspect = false
                        else chat.submit(question)
                    }
                },
                pickHost = pickHost,
                switchMode = switchMode,
            )
        }
    }
    }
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
private fun QuestionBubble(text: String, attached: Boolean) {
    Box(Modifier.fillMaxWidth().padding(start = 32.dp), contentAlignment = Alignment.CenterEnd) {
        Column(Modifier.widthIn(max = 460.dp).background(ShellColors.AccentSurface, CardShape).padding(horizontal = 14.dp, vertical = 10.dp)) {
            SelectionContainer { Text(text, style = MaterialTheme.typography.bodyLarge, color = ShellColors.TextHi) }
            if (attached) Text("Terminal output attached", style = MaterialTheme.typography.labelMedium, color = ShellColors.TextLo)
        }
    }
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
