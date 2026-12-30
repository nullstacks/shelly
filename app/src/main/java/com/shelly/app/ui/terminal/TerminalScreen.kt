package com.shelly.app.ui.terminal

import com.shelly.app.ui.components.ShellyTextPicker

import com.shelly.app.ui.design.*

import com.shelly.app.ui.components.ShellIcon
import androidx.compose.ui.platform.testTag
import com.shelly.app.ui.components.ShellIcons
import android.content.ClipboardManager
import com.shelly.app.ui.components.GlassSurface
import androidx.compose.foundation.background
import com.shelly.app.ui.components.ShellBuddy
import com.shelly.app.ui.components.Pose
import androidx.compose.foundation.layout.*
import androidx.activity.compose.BackHandler
import com.shelly.app.ui.ai.AssistantViewModel
import com.shelly.app.ui.ai.TerminalAssistant
import com.shelly.app.ui.ai.ReadOutput
import com.shelly.app.ui.ai.canInsert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.di.ServiceLocator
import com.shelly.app.data.ConnectionBarPosition
import com.shelly.app.data.*
import com.shelly.app.data.CommandSource
import com.shelly.app.data.Snippet
import com.shelly.app.ui.components.historyTime
import com.shelly.app.ui.components.StatusDot
import com.shelly.app.ui.theme.*

/** Lives only for this tab and connection. Selection is never stored in a saved-state bundle. */
internal class AssistantSheet {
    val outputReview = mutableStateOf<String?>(null)
    /** Read the visible screen when the assistant opens without a selection. */
    var attachVisible = false
    /** Visible screen text, masked, to attach without an extra review step. Consumed once. */
    val autoAttachment = mutableStateOf<String?>(null)
    var visible by mutableStateOf(false)
        private set
    private var reading = false

    fun open(read: ReadOutput, isCurrent: () -> Boolean, hideKeyboard: () -> Unit) {
        if (reading || visible) return
        reading = true
        fun show(review: String? = null, attach: String? = null) {
            reading = false
            if (isCurrent()) {
                outputReview.value = review
                autoAttachment.value = attach
                hideKeyboard()
                visible = true
            }
        }
        // Hiding the IME resizes xterm and can clear its selection. Read before either UI change.
        read(true) { selection ->
            if (!reading) return@read
            if (selection.isNotBlank()) show(review = com.shelly.app.ui.ai.reviewedOutput(selection))
            else if (attachVisible) read(false) { screen ->
                if (!reading) return@read
                show(attach = screen.takeIf { it.isNotBlank() }?.let { com.shelly.app.ui.ai.reviewedOutput(it) })
            } else show()
        }
    }

    fun dismiss() {
        reading = false
        visible = false
        outputReview.value = null
        autoAttachment.value = null
    }

    fun submit(code: String, tab: TerminalTab, current: TerminalTab?, send: (String) -> Boolean): Boolean {
        if (!visible || tab !== current || !tab.status.value.connected || !canInsert(code)) return false
        if (!send(code)) return false
        // A second tap can arrive before the next composition removes the buttons.
        dismiss()
        return true
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TerminalScreen(
    vm: TerminalViewModel, assistant: AssistantViewModel, onAssistantSettings: () -> Unit,
    files: List<WorkspaceDockItem> = emptyList(),
    resumeFiles: (String) -> Unit = {},
    newFiles: (String) -> Unit = {},
    agents: List<com.shelly.app.ui.agents.AgentSession> = emptyList(),
    openAgent: (com.shelly.app.ui.agents.AgentSession) -> Unit = {},
    onBack: () -> Unit,
) {
    val repo = ServiceLocator.repo
    val settings by repo.settings.collectAsStateWithLifecycle()
    val hosts = com.shelly.app.ui.local.rememberShellHosts(repo.hosts.collectAsStateWithLifecycle().value, settings.workspace.localLinux)
    val snippets by repo.snippets.collectAsStateWithLifecycle()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val active by vm.active.collectAsStateWithLifecycle()
    val hostsById = remember(hosts) { hosts.associateBy { it.id } }
    val statuses = tabs.map { tab -> key(tab) { tab.status.collectAsStateWithLifecycle().value } }
    // Keep the most recent inactive renderer while this workspace is visible.
    var generation by remember { mutableIntStateOf(0) }
    LaunchedEffect(tabs.isEmpty()) { if (tabs.isEmpty()) onBack() }
    val selectedIndex = tabs.indexOfFirst { it.id == active }
    val selectedStatus = statuses.getOrNull(selectedIndex)
    val activeTab = tabs.getOrNull(selectedIndex)
    val hasHistory by remember(repo, activeTab) {
        repo.history.map { records -> records.any { it.hostId == activeTab?.hostId } }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = remember(repo, activeTab) { repo.history.value.any { it.hostId == activeTab?.hostId } })
    val provider=remember(assistant.config, activeTab) { assistant.forHost(activeTab?.hostId) }
    fun saveFontSize(size: Float) {
        val normalized = terminalFontSize(size)
        val current = repo.settings.value
        if (normalized != current.fontSize) runCatching { repo.updateSettings(current.copy(fontSize = normalized)) }
    }
    var recentTabs by remember { mutableStateOf(emptyList<TerminalTab>()) }
    val renderTabs = remember(tabs, activeTab, recentTabs) {
        (listOfNotNull(activeTab) + recentTabs.filter { it in tabs }).distinct().take(2)
    }
    SideEffect { if (recentTabs != renderTabs) recentTabs = renderTabs }
    val bridges = renderTabs.associateWith { tab ->
        key(tab, generation) {
            remember {
                TerminalBridge(tab, allowSessionPreview = { repo.settings.value.workspace.sessionPreviews }) { size ->
                    if (vm.tabs.value.firstOrNull { it.id == vm.active.value } === tab) saveFontSize(size.toFloat())
                }
            }
        }
    }
    val activeBridge = activeTab?.let(bridges::get)
    val activeLabel = hostsById[activeTab?.hostId]?.label ?: "Host"
    val connected = selectedStatus?.connected == true
    val ime = WindowInsets.ime
    val density = androidx.compose.ui.platform.LocalDensity.current
    val imeVisible by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val banner = LocalBanner.current
    val context = LocalContext.current
    var shortcutsVisible by rememberSaveable { mutableStateOf(true) }
    var keyboardLocked by rememberSaveable { mutableStateOf(false) }
    var hostPicker by rememberSaveable { mutableStateOf<WorkspaceTabType?>(null) }
    var snippetPicker by remember(activeTab) { mutableStateOf(false) }
    var shortcuts by remember { mutableStateOf(runCatching {storage.shortcuts()}.getOrElse{ShortcutLayout.defaults()}) }
    var editKeys by remember { mutableStateOf(false) }
    if(editKeys) androidx.compose.ui.window.Dialog(onDismissRequest={editKeys=false},
        properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false,dismissOnClickOutside=false)){
        Surface(Modifier.fillMaxSize(),color=ShellColors.Ink){
            ShortcutEditor(onSaved={shortcuts=it}) {editKeys=false}
        }
    }
    var chosenSnippet by remember(activeTab) { mutableStateOf<Snippet?>(null) }
    var historyPicker by remember(activeTab) { mutableStateOf(false) }
    var chosenCommand by remember(activeTab) { mutableStateOf<String?>(null) }
    var pendingPaste by remember(activeTab) { mutableStateOf<String?>(null) }
    val sheet = remember(activeBridge, connected, provider.enabled) { AssistantSheet() }
    DisposableEffect(sheet) { onDispose { sheet.dismiss() } }
    fun currentTab() = vm.tabs.value.firstOrNull { it.id == vm.active.value }
    val uploadState by vm.uploads.state.collectAsStateWithLifecycle()
    val thisUpload = uploadState?.takeIf { it.tab === activeTab }
    val pickUpload = rememberUploadPicker(vm.uploads, activeTab, ::currentTab)
    val canUpload = connected && activeTab?.connectedEndpoint != null && uploadState !is TerminalUploadState.Sending &&
        hostsById[activeTab.hostId]?.local != true

    fun askAssistant() {
        if (provider.model.isBlank()) return onAssistantSettings()
        if (activeTab == null || activeBridge == null) return
        sheet.attachVisible = provider.autoAttach
        sheet.open({selected,receive->activeBridge.readOutput(selected){output->
            receive(output.ifBlank{if(!connected)selectedStatus?.message.orEmpty() else ""})
        }}, {
            provider.enabled && currentTab() === activeTab && activeTab.status.value.connected == connected
        }, activeBridge::hideKeyboard)
    }
    var query by remember(activeTab){mutableStateOf<String?>(null)}
    var confirmClose by remember(activeTab) { mutableStateOf(false) }
    val availableHosts = hosts
    val root = LocalView.current
    val keepAwake = settings.keepAwake && statuses.any { it.connected }
    DisposableEffect(root, keepAwake) {
        val previous = root.keepScreenOn
        if (keepAwake) root.keepScreenOn = true
        onDispose { root.keepScreenOn = previous }
    }

    LaunchedEffect(activeBridge, keyboardLocked) { activeBridge?.lockKeyboard(keyboardLocked) }

    fun toggleKeyboard() {
        if (imeVisible) activeBridge?.hideKeyboard()
        else {
            // Asking for the keyboard explicitly ends free-hand mode.
            if (keyboardLocked) { keyboardLocked = false; activeBridge?.lockKeyboard(false) }
            activeBridge?.keyboard()
        }
    }

    fun paste(text: String) {
        if (activeBridge?.paste(text) == false) {
            banner("The terminal is still loading.")
            return
        }
        // Lines that end in a line break run as soon as they are pasted. A trailing partial line is recorded on Enter.
        val lines = text.split("\r\n", "\n", "\r")
        val complete = if (text.endsWith("\n") || text.endsWith("\r")) lines else lines.dropLast(1)
        activeTab?.recordCommands(complete.filter(String::isNotBlank), CommandSource.PASTE)
    }

    fun readClipboard() {
        val text = runCatching {
            context.getSystemService(ClipboardManager::class.java)?.primaryClip?.getItemAt(0)?.text?.toString()
        }.getOrNull()
        when {
            text != null && text.length > 100_000 -> banner("Paste less than 100,000 characters at once.")
            text.isNullOrEmpty() -> banner("No text on the clipboard.")
            text.any { it.isISOControl() && it != '\t' } -> pendingPaste = text
            else -> paste(text)
        }
    }

    fun perform(action: KeyAction) {
        when (action) {
            KeyAction.Lock -> {
                keyboardLocked = !keyboardLocked
                banner(if (keyboardLocked) "Keyboard locked. Tap freely to scroll and select." else "Keyboard unlocked.")
            }
            KeyAction.Upload -> if (canUpload) pickUpload()
            KeyAction.Keyboard -> toggleKeyboard()
            KeyAction.Paste -> if (connected) readClipboard()
            KeyAction.Find -> if (query == null) query = ""
            KeyAction.Snippets -> if (connected) snippetPicker = true
            KeyAction.Assistant -> askAssistant()
        }
    }

    val joinBars = settings.workspace.connectionBarPosition == ConnectionBarPosition.Bottom &&
        activeBridge != null && shortcutsVisible
    val joinedTray = remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    TerminalChrome(
        position = settings.workspace.connectionBarPosition,
        modifier = Modifier.fillMaxSize().background(terminalPalette(settings.scheme).background).systemBarsPadding().imePadding(),
        connectionBar = {
            Column(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 3.dp, bottom = if (joinBars) 0.dp else 3.dp)) {
                // The expanded shortcut tray opens above the merged box, aligned to its left edge.
                if (joinBars) joinedTray.value?.let { tray ->
                    Box(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.BottomStart) { tray() }
                }
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = if (joinBars) JoinedTopShape else TerminalBarShape,
                ) {
                    Row(Modifier.heightIn(min = TerminalControlHeight).padding(horizontal = 1.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (query != null && activeBridge != null) {
                            key(activeBridge) {
                                FindOutput(query.orEmpty(), { query = it }, activeBridge::find) { query = null }
                            }
                        } else if (activeBridge != null && activeBridge.hasSelection) {
                            BackHandler { activeBridge.clearSelection() }
                            ShellyIconButton(activeBridge::clearSelection, BarButton) { ShellIcon(ShellIcons.Close, "Clear selection") }
                            val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360 ||
                                androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f
                            if (compact) ShellyIconButton(activeBridge::copySelection, BarButton) {
                                ShellIcon(ShellIcons.ContentCopy, "Copy", tint = ShellColors.Accent)
                            } else ShellyTextButton(activeBridge::copySelection, Modifier.height(TerminalControlHeight)) {
                                ShellIcon(ShellIcons.compact(ShellIcons.ContentCopy), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy")
                            }
                            Spacer(Modifier.weight(1f))
                            ShellyIconButton({activeBridge.readOutput(true){query=it.lineSequence().first().take(512)}}, BarButton){ShellIcon(ShellIcons.Search,"Find selection")}
                            ShellyIconButton(activeBridge::selectVisible, BarButton) { ShellIcon(ShellIcons.SelectAll, "Select visible text") }
                            ShellyIconButton({ activeBridge.clearSelection(); readClipboard() }, BarButton, enabled = connected) {
                                ShellIcon(ShellIcons.ContentPaste, "Paste from clipboard")
                            }
                            if (provider.enabled && provider.model.isNotBlank()) {
                                ShellyIconButton(::askAssistant, BarButton) {
                                    ShellIcon(ShellIcons.Assistant, "AI Assistant", tint = ShellColors.Accent)
                                }
                            }
                        } else {
                            DockIcon(ShellIcons.ArrowBack, "Back", onBack)
                            WorkspaceDockTabs(
                                entries = tabs.mapIndexed { index, tab ->
                                    val host = hostsById[tab.hostId]?.label ?: "Host"
                                    val status = statuses[index]
                                    WorkspaceDockItem(tab.id, ("$host " + tab.title).trim(), WorkspaceTabType.Terminal,
                                        connected = status.connected, connecting = status.connecting)
                                } + files,
                                active = active?.let { "Terminal:$it" },
                                onSelect = { item ->
                                    if (item.type == WorkspaceTabType.Terminal) vm.open(item.id) else resumeFiles(item.id)
                                },
                                onCloseActive = { confirmClose = true },
                                modifier = Modifier.weight(1f),
                            )
                            agents.firstOrNull { activeTab?.mux != null && it.hostId == activeTab.hostId && it.pane.mux == activeTab.mux }?.let { agent ->
                                val waiting = agent.state == com.shelly.app.data.agents.AgentState.NeedsYou
                                DockIcon(com.shelly.app.ui.agents.agentIcon(agent.kind),
                                    if (waiting) "Open ${agent.kind.label}, it needs you" else "Open ${agent.kind.label}",
                                    { openAgent(agent) }, tint = if (waiting) ShellColors.Amber else ShellColors.TextHi)
                            }
                            if (activeTab != null && provider.enabled) {
                                val waiting = !sheet.visible && assistant.needsApproval(activeTab)
                                Box {
                                    DockIcon(ShellIcons.Assistant, if (waiting) "AI Assistant, agent needs approval" else "AI Assistant",
                                        ::askAssistant, tint = ShellColors.Accent)
                                    if (waiting) Box(Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 4.dp).size(9.dp)
                                        .background(ShellColors.Amber, androidx.compose.foundation.shape.CircleShape))
                                }
                            }
                            if (availableHosts.isNotEmpty() && settings.workspace.shows(Feature.TerminalNewTab)) {
                                NewConnectionButton({ hostPicker = it })
                            }
                            if (activeTab != null) {
                                key(activeTab) {
                                    TerminalActions(
                                        connected = connected,
                                        hasSnippets = snippets.isNotEmpty(),
                                        shortcutsVisible = shortcutsVisible,
                                        imeVisible = imeVisible,
                                        fontSize = settings.fontSize,
                                        onFontSize = ::saveFontSize,
                                        onPaste = ::readClipboard,
                                        onFind = { query="" }, onLast={activeBridge?.lastOutput()},
                                        onSelect = { activeBridge?.selectVisible() },
                                        onSnippets = { snippetPicker = true },
                                        hasHistory = hasHistory,
                                        onHistory = { historyPicker = true },
                                        onToggleShortcuts = { shortcutsVisible = !shortcutsVisible },
                                        missing = listOf(KeyAction.Keyboard, KeyAction.Lock, KeyAction.Upload).filter { action ->
                                            !shortcutsVisible || shortcuts.items.none { it.action == action &&
                                                (it.area == KeyArea.Bar || it.area == KeyArea.Pinned) }
                                        },
                                        keyboardLocked = keyboardLocked, canUpload = canUpload,
                                        onAction = ::perform,
                                        onClose = { confirmClose = true },
                                    )
                                }
                            }
                        }
                    }
                }
                if(activeTab!=null && remember(activeTab){com.shelly.app.ui.library.production(activeTab.hostId)}) {
                    Text("PRODUCTION · $activeLabel", Modifier.fillMaxWidth()
                        .background(ShellColors.Danger.copy(alpha=.13f), TerminalKeyShape)
                        .padding(horizontal=12.dp,vertical=4.dp), color = ShellColors.Danger)
                }
                if (selectedStatus != null && (!selectedStatus.connecting || activeBridge?.failed == true)) {
                    ConnectionBanner(selectedStatus) { if (selectedStatus.connecting) activeTab?.let(vm::cancel) else active?.let(vm::reconnect) }
                }
            }
        },
        viewport = {
            Box(Modifier.fillMaxSize().background(terminalPalette(settings.scheme).background).clipToBounds()) {
                if (activeBridge != null) {
                    if (activeBridge.failed) {
                        Column(Modifier.align(Alignment.Center).padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Terminal display stopped", style = MaterialTheme.typography.titleMedium)
                            Text("Reload the display without running your commands again.", style = MaterialTheme.typography.bodyMedium)
                            ShellyButton({ generation++ }) { Text("Reload terminal") }
                        }
                    }
                }
                for (bridge in bridges.values.reversed()) key(bridge) {
                    if (!bridge.failed) TerminalSurface(bridge, settings, bridge === activeBridge, Modifier.fillMaxSize())
                }
                if (activeTab != null && selectedStatus != null && activeBridge?.failed != true) key(activeTab) {
                    ShellyConnectionRain(selectedStatus, terminalPalette(settings.scheme), Modifier.align(Alignment.Center), local = hostsById[activeTab.hostId]?.local == true) {
                        vm.cancel(activeTab)
                    }
                }
                if (thisUpload != null) UploadStatus(thisUpload, vm.uploads::cancel, vm.uploads::dismiss,
                    Modifier.align(Alignment.BottomCenter).padding(horizontal = 10.dp, vertical = 7.dp))
                if (activeBridge?.awayFromBottom == true && (thisUpload == null || thisUpload is TerminalUploadState.Review)) {
                    ShellyFilledIconButton(
                        activeBridge::latestOutput,
                        Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp),
                    ) {
                        ShellIcon(ShellIcons.VerticalAlignBottom, "Jump to latest output")
                    }
                }
            }
        },
        shortcuts = {
            if (activeBridge != null && shortcutsVisible) {
                val haptic = LocalHapticFeedback.current
                key(activeTab) {
                    TerminalKeyBar(activeBridge.modifier,imeVisible,{ action ->
                            if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            perform(action)
                        },shortcuts,{editKeys=true},
                            { k -> when (k.action) {
                                null -> connected && (k.kind != KeyKind.Snippet || snippets.any { it.id == k.value })
                                KeyAction.Upload -> canUpload
                                KeyAction.Paste -> connected
                                KeyAction.Snippets -> connected && snippets.isNotEmpty()
                                else -> true
                            } },
                        shown = { it != KeyAction.Assistant || provider.enabled },
                        terminalBackground = terminalPalette(settings.scheme).background, joined = joinBars, joinedTray = joinedTray,
                        keyboardLocked = keyboardLocked) { k ->
                        if (!connected || activeTab !== currentTab()) return@TerminalKeyBar
                        if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        when(k.kind){
                            KeyKind.BuiltIn,KeyKind.Special -> activeBridge.key(k.value)
                            KeyKind.Combo -> activeBridge.chord(k.value)
                            KeyKind.Insert -> activeBridge.paste(k.value)
                            KeyKind.Snippet -> chosenSnippet=snippets.find{it.id==k.value}
                            KeyKind.Action -> Unit
                        }
                    }
                }
            }
        },
    )
    if (thisUpload is TerminalUploadState.Review) {
        UploadReview(thisUpload, activeLabel, { vm.uploads.submit(currentTab()) }, vm.uploads::dismiss)
    }
    // The agent can keep reading the screen after its sheet closes, but only while this terminal is shown.
    if (provider.agent && provider.enabled && provider.model.isNotBlank() && activeTab != null && activeBridge != null) {
        val run = assistant.agentFor(activeTab)
        DisposableEffect(run, activeBridge, sheet.visible) {
            run?.terminal = activeBridge::readOutput
            onDispose { run?.terminal = null }
        }
    }
    if (sheet.visible && provider.enabled && activeTab != null && activeBridge != null) {
        key(activeTab) {
            val chat = assistant.conversation(activeTab)
            val auto by sheet.autoAttachment
            LaunchedEffect(auto) {
                // Don't replace output the person already attached or is reviewing.
                auto?.let { if (chat.attachment.isBlank() && !chat.busy && !chat.agentOn && chat.locked == null) { chat.attachment = it; chat.touched() } }
                sheet.autoAttachment.value = null
            }
            TerminalAssistant(
                assistant, activeTab, provider.model, activeLabel, activeBridge::readOutput,
                insert = if (!connected) null else ({ code ->
                    sheet.submit(code, activeTab, currentTab(), activeBridge::paste)
                }),
                onRun = if (!connected || !provider.showRun) null else ({ code ->
                    sheet.submit(code, activeTab, currentTab()) {
                        provider.enabled && provider.showRun && activeTab.run(it, CommandSource.AI)
                    }
                }),
                outputReview = sheet.outputReview,
                onClose = sheet::dismiss,
            )
        }
    }
    hostPicker?.let { kind ->
        ConnectionHostPicker(kind, availableHosts, onDismiss = { hostPicker = null }) { host ->
            hostPicker = null
            if (kind == WorkspaceTabType.Terminal) vm.create(host.id) else newFiles(host.id)
        }
    }
    if (snippetPicker) {
        ShellyTextPicker("Run a snippet", "Search snippets", snippets, { it.id }, { it.title }, { it.command },
            onDismiss = { snippetPicker = false }, onSelect = { snippet -> snippetPicker = false; chosenSnippet = snippet })
    }
    if (historyPicker) {
        val history by repo.history.collectAsStateWithLifecycle()
        // Newest first, one entry per distinct command.
        val recent = remember(history, active) {
            history.filter { it.hostId == activeTab?.hostId }.distinctBy { it.command }
        }
        ShellyTextPicker("Run from history", "Search commands", recent, { it.id }, { it.command }, { "${it.source.label} · ${historyTime(it.at)}" },
            onDismiss = { historyPicker = false }, onSelect = { record -> historyPicker = false; chosenCommand = record.command },
            sorted = false, monospaceTitle = true, emptyText = "Commands you run on $activeLabel appear here.")
    }
    chosenCommand?.let { command ->
        ShellyAlert(presentation = Presentation.Action,
            onDismissRequest = { chosenCommand = null },
            title = { Text("Run on $activeLabel?") },
            text = { TerminalTextPreview(command) },
            confirmButton = { ShellyTextButton({
                activeTab?.run(command, CommandSource.HISTORY)
                chosenCommand = null
            }, enabled = connected) { Text("Run") } },
            dismissButton = { ShellyTextButton({ chosenCommand = null }) { Text("Cancel") } },
        )
    }
    chosenSnippet?.let { snippet ->
        val values=remember(snippet){mutableStateMapOf<String,String>()}
        val ready=runCatching{com.shelly.app.ui.library.resolve(snippet.command,values)}
        ShellyAlert(presentation = Presentation.Action,
            onDismissRequest = { chosenSnippet = null },
            title = { Text("Run ${snippet.title}?") },
            text = { Column{com.shelly.app.ui.library.Inputs(snippet.command,values); TerminalTextPreview(ready.getOrNull()?:ready.exceptionOrNull()?.message.orEmpty())} },
            confirmButton = { ShellyTextButton({
                activeTab?.run(ready.getOrThrow(), CommandSource.SNIPPET)
                chosenSnippet = null
            }, enabled = connected&&ready.isSuccess) { Text("Run") } },
            dismissButton = { ShellyTextButton({ chosenSnippet = null }) { Text("Cancel") } },
        )
    }
    pendingPaste?.let { text ->
        ShellyAlert(presentation = Presentation.Action,
            onDismissRequest = { pendingPaste = null },
            title = { Text("Paste into $activeLabel?") },
            text = { TerminalTextPreview(text, "Line breaks and control characters can run input immediately.") },
            confirmButton = { ShellyTextButton({ paste(text); pendingPaste = null }, enabled = connected) { Text("Paste") } },
            dismissButton = { ShellyTextButton({ pendingPaste = null }) { Text("Cancel") } },
        )
    }
    if (confirmClose && activeTab != null) {
        ShellyConfirmation("Close $activeLabel?",
            if (thisUpload is TerminalUploadState.Sending)
                "Closing disconnects the shell and stops the upload. A partial file may remain in the temporary folder."
            else "This disconnects the shell and removes its tab.",
            { confirmClose = false }, label = "Close session", presentation = Presentation.Disconnect) {
            vm.close(activeTab.id)
        }
    }
}

@Composable
internal fun ConnectionBanner(status: TerminalStatus, onReconnect: () -> Unit) {
    if (status.connected) return
    val tint = if (status.connecting) ShellColors.TextLo else ShellColors.Danger
    Row(
        Modifier.fillMaxWidth().background(tint.copy(alpha = .10f)).heightIn(min = 40.dp)
            .padding(start = 16.dp, end = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (status.connecting) ShellBuddy(Modifier.size(30.dp).testTag("connecting-shell"), Pose.Connecting)
        else StatusDot(status.connected)
        Text(status.message, Modifier.weight(1f).padding(vertical = 8.dp), color = tint, maxLines = 3, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono))
        ShellyTextButton(onReconnect) { Text(if(status.connecting)"Cancel" else "Reconnect") }
    }
}
