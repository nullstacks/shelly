@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.shelly.app.ui.agents

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.agents.*
import com.shelly.app.data.validMux
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.terminal.TerminalViewModel
import com.shelly.app.ui.terminal.terminalPalette
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

private val SidebarWidth = 280.dp
private val PaneWidth = 420.dp

@Composable
internal fun AgentWorkspace(vm: AgentsViewModel, hostId: String, key: String, terminal: TerminalViewModel,
    back: () -> Unit, open: (AgentSession) -> Unit, newAgent: () -> Unit, openShell: (String) -> Unit) {
    val sessions = vm.sessions
    val live = sessions.firstOrNull { it.id == "$hostId/$key" }
    var last by remember(key) { mutableStateOf<AgentSession?>(null) }
    if (live != null) SideEffect { last = live }
    val link = vm.link(hostId)
    val state by link.state.collectAsState()
    val session = live ?: last?.copy(state = AgentState.Ended, online = false)
    var drawer by rememberSaveable { mutableStateOf(false) }
    DisposableEffect(hostId) { vm.enter(hostId); onDispose { vm.leave(hostId) } }
    val sidebar: @Composable (Boolean) -> Unit = { fixed ->
        Sidebar(vm, sessions, "$hostId/$key", terminal, fixed, { drawer = false; if (it.id != "$hostId/$key") open(it) }, { drawer = false; newAgent() }, openShell)
    }
    Surface(Modifier.fillMaxSize(), color = ShellColors.Ink) {
        if (session == null) return@Surface Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(4.dp)) { WorkspaceBack(back) }
            Spacer(Modifier.weight(1f))
            when (val now = state) {
                is LinkState.Offline -> {
                    WorkspaceEmpty(ShellIcons.Dns, "Can’t reach ${vm.host(hostId)?.label ?: "this host"}", now.message)
                    ShellyButton(link::retry) { Text("Try again") }
                }
                LinkState.Online -> WorkspaceEmpty(ShellIcons.Terminal, "This session has ended", "It is no longer on ${vm.host(hostId)?.label ?: "the host"}.")
                else -> { ShellyProgress(Modifier.size(32.dp)); Text("Connecting to ${vm.host(hostId)?.label ?: "the host"}…", Modifier.padding(16.dp), color = ShellColors.TextLo) }
            }
            Spacer(Modifier.weight(1.4f))
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 840.dp
            val roomy = maxWidth >= SidebarWidth + PaneWidth + 480.dp
            var review by rememberSaveable { mutableStateOf<Int?>(null) }
            val main: @Composable (Modifier) -> Unit = { modifier ->
                WorkspacePage(vm, vm.desk(hostId, key), session, live == null && state == LinkState.Online, terminal, state, modifier, if (wide) maxHeight * .7f else maxHeight * .62f,
                    back, if (wide) null else ({ drawer = true }), { review = it }) { fresh -> open(session.copy(pane = fresh)) }
            }
            val pane: @Composable (Modifier, Boolean) -> Unit = { modifier, sheet ->
                ProjectReview(vm.desk(hostId, key), session, review ?: 1, { review = it }, { review = null }, modifier, sheet)
            }
            if (wide) Row(Modifier.fillMaxSize()) {
                if (review == null || roomy) {
                    Box(Modifier.width(SidebarWidth).fillMaxHeight()) { sidebar(true) }
                    VerticalDivider(color = CardBorder)
                }
                main(Modifier.weight(1f))
                if (review != null) {
                    VerticalDivider(color = CardBorder)
                    BackHandler { review = null }
                    pane(Modifier.width(PaneWidth).fillMaxHeight().statusBarsPadding().navigationBarsPadding(), false)
                }
            }
            // The status icons suit the terminal, so its color continues behind them above the panels at its sides.
            if (wide) vm.desk(hostId, key).backdrop?.let { Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(it)) }
            else {
                ShellyDrawer(drawer, { drawer = false }, { sidebar(false) }) { main(Modifier) }
                if (review != null) ShellySheet({ review = null }, pages = true) { pane(Modifier.fillMaxWidth().weight(1f), true) }
            }
        }
    }
}

@Composable
private fun WorkspacePage(vm: AgentsViewModel, desk: AgentDesk, session: AgentSession, gone: Boolean, terminal: TerminalViewModel, link: LinkState, modifier: Modifier, cardHeight: Dp,
    back: () -> Unit, openSidebar: (() -> Unit)?, review: (Int) -> Unit, openSession: (AgentPane) -> Unit) {
    val repo = ServiceLocator.repo
    val settings by repo.settings.collectAsStateWithLifecycle()
    val snippets by repo.snippets.collectAsStateWithLifecycle()
    val tabs by terminal.tabs.collectAsStateWithLifecycle()
    val pane = session.pane
    val online = session.online
    val scope = rememberCoroutineScope()
    var setup by remember { mutableStateOf(false) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var agents by remember(desk) { mutableStateOf(false) }
    var agent by remember(desk) { mutableStateOf<SubAgent?>(null) }
    var headerHeight by remember { mutableIntStateOf(0) }
    // The path outlives the report, so an ended conversation can still be read.
    var transcript by remember(desk) { mutableStateOf<String?>(null) }
    session.report?.transcript?.let { path -> SideEffect { transcript = path } }
    val chatReady = session.kind.chat && transcript != null
    val inTerminal = if (chatReady) desk.terminal ?: false else true

    SideEffect { desk.direct = inTerminal }
    val attach = rememberAttach(desk, session, snippets, inTerminal)

    if (pane.kind != null) SideEffect { desk.lastKind = pane.kind }
    LaunchedEffect(desk, session.kind, transcript) { transcript?.let { desk.follow(session.kind, it) } }
    val currentActivity = rememberUpdatedState(session.at)
    LaunchedEffect(desk, pane.folder, online, session.kind) {
        if (!online) return@LaunchedEffect
        desk.showProject(pane.folder)
        launch { desk.loadHints(session.kind, pane.folder) }
        // Opening already requested status. Only subsequent activity needs a delayed refresh.
        snapshotFlow { currentActivity.value }.drop(1).collectLatest {
            delay(1_500)
            desk.refreshGit(pane.folder)
        }
    }
    LaunchedEffect(desk, online, desk.loaded, session.state, inTerminal) {
        if (online && desk.loaded && !inTerminal && (session.kind == AgentKind.Claude || session.kind == AgentKind.OpenCode) && session.state != AgentState.Ended) desk.readMode(pane)
    }
    LaunchedEffect(desk, online, session.kind) {
        if (online && (session.kind.chat || session.kind == AgentKind.Hermes) && desk.chatInstalled == null) desk.chatInstalled =
            try { vm.installer(session.hostId).installed(session.kind) } catch (failure: CancellationException) { throw failure } catch (_: Exception) { null }
    }

    val tab = tabs.firstOrNull { it.hostId == session.hostId && it.mux == pane.mux }
    LaunchedEffect(inTerminal, tab == null, online) {
        if (!inTerminal || tab != null || !online || !validMux(pane.mux)) return@LaunchedEffect
        // Attaching shows the session's current window, so make it this pane's.
        // A swipe may have left the pane scrolled up, where keys don't reach the agent.
        try { desk.link.bringUp(pane) } catch (failure: CancellationException) { throw failure } catch (_: Exception) { }
        val previous = terminal.active.value
        terminal.create(session.hostId, pane.mux, if (pane.terminal.isEmpty()) pane.session else pane.project)
        desk.tab = terminal.active.value
        previous?.let(terminal::open)
    }
    val activity = androidx.activity.compose.LocalActivity.current
    DisposableEffect(desk) {
        onDispose {
            if (activity?.isChangingConfigurations != true) desk.tab?.let { terminal.close(it); desk.tab = null }
        }
    }

    // The terminal has its own colors. In that view they reach every edge.
    val backdrop = if (inTerminal) terminalPalette(settings.scheme).background else ShellColors.Ink
    SystemBars(backdrop.luminance() > .5f)
    SideEffect { desk.backdrop = backdrop.takeIf { inTerminal } }
    Box(modifier.fillMaxSize().background(backdrop).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        val density = LocalDensity.current
        val top = with(density) { headerHeight.toDp() }
        Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
            AnimatedContent(inTerminal, Modifier.weight(1f), transitionSpec = { fadeIn(ShellyMotion.tabIn) togetherWith fadeOut(ShellyMotion.tabOut) }, label = "View") { asTerminal ->
                if (!asTerminal) return@AnimatedContent Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    CompositionLocalProvider(LocalPictures provides PictureSource(desk.pictures, transcript.orEmpty(), pane.folder), LocalSubagent provides { agent = it; agents = true }) {
                        AgentChat(desk, session, PaddingValues(top = top + 12.dp, bottom = 12.dp), Modifier.widthIn(max = 760.dp).fillMaxSize())
                    }
                }
                // After it ended, what it left on the screen is worth seeing. Once its session is closed, there is only the login.
                val cover = TerminalCover(session.kind, if (gone) "" else if (desk.covered) "Starting ${session.kind.label}…" else "Connecting…", desk.covered)
                Column(Modifier.fillMaxSize().padding(top = top)) {
                    val ended = session.state == AgentState.Ended
                    val speech = if (ended) null else rememberSpeech(desk::insert)
                    val extras = if (ended) null else TerminalExtras(
                        { AgentBarStart(session, { desk.terminal = false }.takeIf { chatReady }, attach) },
                        { keyboard, enter -> AgentBarEnd(session, speech?.start, keyboard, { desk.stop(pane) }, enter) },
                        speech?.dictation?.takeIf { it.listening }?.let { { AgentBarListening(it) } }, speech?.busy == true)
                    if (tab != null) TerminalPane(terminal, tab, settings, snippets, Modifier.weight(1f), desk.typing, !ended || desk.usingShell, !ended && !session.kind.custom, extras, desk.usingShell && session.state == AgentState.Ended,
                        cover,
                        attached = { try { desk.clean(pane) } catch (failure: CancellationException) { throw failure } catch (_: Exception) { } },
                        keyboard = { try { desk.link.leaveScroll(pane) } catch (failure: CancellationException) { throw failure } catch (_: Exception) { } },
                        // Chat can become ready at any moment. It must not take the terminal away from someone who types.
                        typed = { if (desk.terminal == null) desk.terminal = true }) {
                        Notices(vm, desk, session, chatReady, { desk.terminal = false }, { setup = true })
                        AgentBarNotes(desk)
                    } else Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally) {
                        if (!validMux(pane.mux)) WorkspaceEmpty(ShellIcons.Terminal, "Can’t open this terminal", "Rename the tmux session using only letters, numbers, - and _.")
                        else if (online) Cover(cover, terminalPalette(settings.scheme), true, uncover = null)
                    }
                }
            }
            if (link is LinkState.Offline) Row(Modifier.padding(horizontal = PageGutter).padding(bottom = 8.dp).fillMaxWidth().background(ShellColors.Raised, ControlShape)
                .padding(start = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
                ShellIcon(ShellIcons.Warning, null, Modifier.size(18.dp), ShellColors.Amber)
                Text(link.message, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium)
                ShellyTextButton(desk.link::retry) { Text("Reconnect") }
            }
            val ask = session.ask
            Box(Modifier.widthIn(max = 760.dp).align(Alignment.CenterHorizontally)) {
                when {
                    session.state == AgentState.Ended && pane.other == null && desk.usingShell && inTerminal -> Unit
                    session.state == AgentState.Ended -> Ended(vm, desk, session, gone, !desk.nothingToResume && !(chatReady && desk.loaded && desk.items.isEmpty()), openSession) { desk.terminal = true; desk.usingShell = true }
                    inTerminal -> Unit
                    ask != null && online -> RequestCard(session, ask, cardHeight, { desk.stop(pane) }, { desk.terminal = true }) { desk.answer(ask, it) }
                    session.state == AgentState.NeedsYou && online -> TerminalAnswer(session) { desk.terminal = true }
                    else -> AgentComposer(desk, session, attach) { desk.terminal = true }
                }
            }
        }
        // Messages scroll under the header. They fade before they reach the clock.
        if (!inTerminal) Box(Modifier.fillMaxWidth().height(top).background(Brush.verticalGradient(.55f to ShellColors.Ink, 1f to ShellColors.Ink.copy(alpha = 0f))))
        Column(Modifier.fillMaxWidth().onSizeChanged { headerHeight = it.height }, horizontalAlignment = Alignment.CenterHorizontally) {
            Header(vm, desk, session, back, openSidebar, review, { preview = true }, { setup = true }, { desk.terminal = !inTerminal }.takeIf { chatReady }, inTerminal, attach, Modifier)
            val inner = remember(desk.items) { subagents(desk.items) }
            if (inner.isNotEmpty() && !inTerminal) AgentsPill(inner) { agent = null; agents = true }
        }
    }
    val host = vm.host(session.hostId)
    if (setup && host != null) AgentSetup(vm, host, session.kind.takeIf { (it.chat || it == AgentKind.Hermes) && desk.chatInstalled == !it.chat }, { desk.chatInstalled = null }) { setup = false }
    val file = transcript
    if (agents && file != null) SubagentSheet(desk, session, file, agent) { agents = false; agent = null }
    if (preview) WebPreview(desk.link, session.pane.folder, session.host) { preview = false }
}

/** The agent isn't there any more: what is left of its session, and how to go on. [gone] means the session was closed too. */
@Composable
private fun Ended(vm: AgentsViewModel, desk: AgentDesk, session: AgentSession, gone: Boolean, resumable: Boolean, open: (AgentPane) -> Unit, useShell: () -> Unit) {
    val scope = rememberCoroutineScope()
    var starting by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val pane = session.pane
    val name = session.kind.label
    val other = pane.other.takeIf { !gone }
    fun start(work: suspend () -> String?) = scope.launch {
        starting = true
        problem = null
        problem = try { work() } catch (failure: CancellationException) { throw failure } catch (failure: Exception) { failure.message ?: "Couldn’t reach the host." }
        starting = false
    }
    fun carryOn() {
        start { desk.link.resume(pane, session.kind, desk.link.startCommand(session.kind, resumable)).also { if (it == null) { desk.started(session.kind, resumable && session.kind.resume != null); desk.terminal = true } } }
    }
    LaunchedEffect(desk.resumeNow) {
        if (!desk.resumeNow) return@LaunchedEffect
        desk.resumeNow = false
        if (!gone && !pane.dead && other == null && session.online) carryOn()
    }
    SurfaceCard(Modifier.padding(horizontal = 6.dp).padding(top = 8.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        Column(Modifier.padding(CardInset), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AgentMark(session.kind)
                Column(Modifier.weight(1f)) {
                    Text(if (gone) "This session was closed" else if (other != null) "$other is running here" else "$name has ended", style = MaterialTheme.typography.titleMedium)
                    Text(when {
                        gone -> "Start $name again in ${pane.project}."
                        pane.dead -> "Its terminal has closed too."
                        other != null -> "$name isn’t in front. Close $other to go on with it."
                        desk.nothingToResume -> "There may be no conversation to resume. Start a new one, or check the terminal."
                        else -> "Its shell is still open in ${pane.project}."
                    }, color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
                }
            }
            problem?.let { StatusBanner(it, true) }
            CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(textAlign = TextAlign.Center)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                    val online = if (gone) vm.link(session.hostId).state.collectAsState().value == LinkState.Online else session.online
                    if (gone || pane.dead) ShellyButton({
                        start {
                            val made = vm.launch(session.hostId, pane.folder, session.kind, pane.runtime)
                            val fresh = kotlinx.coroutines.withTimeoutOrNull(12_000) {
                                vm.link(session.hostId).snapshot.first { all -> all?.panes?.any { it.mux == made } == true }!!.panes.first { it.mux == made }
                            } ?: return@start "It started but didn’t show up. Check the Agents list."
                            vm.desk(session.hostId, fresh.key).started(session.kind)
                            open(fresh)
                            null
                        }
                    }, Modifier.weight(1f).fillMaxHeight(), enabled = online && !starting) { Text(if (starting) "Starting…" else "Start again") }
                    else {
                        ShellySecondaryButton(useShell, Modifier.weight(1f).fillMaxHeight()) { Text(if (other != null) "Show terminal" else "Use shell") }
                        if (other == null) ShellyButton(::carryOn, Modifier.weight(1f).fillMaxHeight(), enabled = online && !starting) { Text(if (starting) "Starting…" else if (session.kind.resume != null && resumable) "Resume" else "Start again") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Notices(vm: AgentsViewModel, desk: AgentDesk, session: AgentSession, chatReady: Boolean, showChat: () -> Unit, setup: () -> Unit) {
    @Composable fun Note(text: String, action: String, act: () -> Unit, dismiss: (() -> Unit)?) {
        SurfaceCard(Modifier.padding(horizontal = 6.dp).padding(bottom = 6.dp)) {
            Row(Modifier.padding(start = CardInset, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                ShellyTextButton(act) { Text(action) }
                if (dismiss != null) ShellyIconButton(dismiss) { ShellIcon(ShellIcons.Close, "Not now", Modifier.size(18.dp)) }
            }
        }
    }
    when {
        chatReady -> if (session.ask != null) Note("${session.kind.label} needs an answer", "Show", showChat, null)
        session.kind == AgentKind.Hermes && desk.chatInstalled == true && session.online -> Note("Shelly no longer has chat for Hermes. Until you turn it off, Hermes waits for the phone before it asks you here.", "Turn off", setup, null)
        !session.kind.chat || desk.setupDismissed || !session.online || session.state == AgentState.Ended -> Unit
        desk.chatInstalled == false -> Note("Read replies and approve actions here, without the terminal.", "Turn on", setup) { desk.setupDismissed = true }
        desk.chatInstalled == true && !desk.starting -> Note("Chat appears after the next message. If it doesn’t, ${if (session.kind == AgentKind.Pi) "send /reload" else "restart ${session.kind.label}"}.", "Got it", { desk.setupDismissed = true }, null)
    }
}

@Composable
private fun Header(vm: AgentsViewModel, desk: AgentDesk, session: AgentSession, back: () -> Unit, openSidebar: (() -> Unit)?, review: (Int) -> Unit,
    preview: () -> Unit, setup: () -> Unit, switchView: (() -> Unit)?, inTerminal: Boolean, attach: List<AttachChoice>, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val git = desk.git
    val changes = git?.files?.map { it.path }?.distinct()?.size ?: 0
    Box(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        GlassSurface(Modifier.widthIn(max = 760.dp).fillMaxWidth(), androidx.compose.foundation.shape.RoundedCornerShape(26.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                WorkspaceBack(back)
                Row(Modifier.weight(1f).clip(ControlShape).then(if (openSidebar != null) Modifier.clickable(onClickLabel = "Show sessions", onClick = openSidebar) else Modifier)
                    .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AgentMark(session.kind, 30.dp)
                    Column(Modifier.weight(1f)) {
                        Text(session.title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StateMark(session.state)
                            Text(listOfNotNull(session.host, session.pane.project.takeIf { it != session.title && it != session.host }, git?.branch?.ifBlank { null }, desk.reader?.model).joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Row(Modifier.clip(ControlShape).clickable { review(if (git == null) 0 else 1) }.heightIn(min = 48.dp).widthIn(min = 48.dp).padding(horizontal = 8.dp)
                    .semantics(mergeDescendants = true) { contentDescription = if (git == null) "Project files" else if (changes == 1) "1 changed file" else "$changes changed files" },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    ShellIcon(if (git == null) ShellIcons.FileTree else ShellIcons.FileDiff, null, Modifier.size(21.dp), ShellColors.Accent)
                    if (changes > 0) Text("$changes", Modifier.padding(start = 4.dp), color = ShellColors.Accent, style = MaterialTheme.typography.labelLarge)
                }
                Box {
                    ShellyIconButton({ menu = true }) { ShellIcon(ShellIcons.MoreHoriz, "More") }
                    AttachMenu(adding, { adding = false }, attach)
                    SessionMenu(vm, session, menu, { menu = false }, null, back) { close ->
                        if (switchView != null) ShellyMenuItem({ Text(if (inTerminal) "Show chat" else "Show terminal") }, { close(); switchView() },
                            leadingIcon = { ShellIcon(if (inTerminal) agentIcon(session.kind) else ShellIcons.Prompt, null, Modifier.size(20.dp)) })
                        // Without a chat, the logo in the bar has this.
                        if (switchView != null && inTerminal && session.state != AgentState.Ended) ShellyMenuItem({ Text("Attach") }, { close(); adding = true },
                            leadingIcon = { ShellIcon(ShellIcons.AttachFile, null) }, enabled = session.online)
                        if (session.state == AgentState.Ended && desk.usingShell) ShellyMenuItem({ Text(if (session.kind.resume != null) "Resume ${session.kind.label}" else "Start ${session.kind.label} again", maxLines = 1, overflow = TextOverflow.Ellipsis) }, { close(); desk.usingShell = false; desk.resumeNow = true },
                            leadingIcon = { ShellIcon(agentIcon(session.kind), null, Modifier.size(20.dp)) })
                        ShellyMenuItem({ Text("Files") }, { close(); review(0) }, leadingIcon = { ShellIcon(ShellIcons.FileTree, null) })
                        if (git != null) ShellyMenuItem({ Text("History") }, { close(); review(2) }, leadingIcon = { ShellIcon(ShellIcons.History, null) })
                        ShellyMenuItem({ Text("Web preview") }, { close(); preview() }, leadingIcon = { ShellIcon(ShellIcons.Compass, null) }, enabled = session.online)
                        if (session.kind.chat) ShellyMenuItem({ Text("Resume a past session") }, {
                            close()
                            if (inTerminal) desk.insert(SlashCommand.past(session.kind)) else desk.draft = SlashCommand.past(session.kind).let { androidx.compose.ui.text.input.TextFieldValue(it, androidx.compose.ui.text.TextRange(it.length)) }
                        }, leadingIcon = { ShellIcon(ShellIcons.Restart, null) }, enabled = session.online && (inTerminal || desk.draft.text.isBlank()))
                        if (session.kind.chat) ShellyMenuItem({ Text("Chat and approvals") }, { close(); setup() }, leadingIcon = { ShellIcon(ShellIcons.Tune, null) })
                    }
                }
            }
        }
    }
}

@Composable
private fun Sidebar(vm: AgentsViewModel, sessions: List<AgentSession>, current: String, terminal: TerminalViewModel, fixed: Boolean,
    open: (AgentSession) -> Unit, newAgent: () -> Unit, openShell: (String) -> Unit) {
    var search by remember { mutableStateOf("") }
    val tabs by terminal.tabs.collectAsStateWithLifecycle()
    val shown = sessions.filter { search.isBlank() || listOf(it.title, it.pane.project, it.host).any { text -> text.contains(search.trim(), true) } }
    val shells = tabs.filter { tab -> tab.mux == null || sessions.none { it.hostId == tab.hostId && it.pane.mux == tab.mux } }
    Column(Modifier.fillMaxSize().background(ShellColors.Surface).then(if (fixed) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)) {
        ShellySearchBar(search, { search = it }, "Search sessions", Modifier.padding(12.dp), compact = true)
        LazyColumn(Modifier.weight(1f)) {
            for ((project, group) in shown.groupBy { it.pane.project + " · " + it.host }) {
                item(key = "p-$project") { SectionLabel(project, topPadding = 8.dp, bottomPadding = 4.dp) }
                items(group, key = { it.id }) { session ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(ControlShape)
                        .background(if (session.id == current) ShellColors.AccentSurface else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { open(session) }.heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AgentMark(session.kind, 28.dp)
                        Text(session.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        StateMark(session.state)
                    }
                }
            }
            if (shells.isNotEmpty() && search.isBlank()) {
                item(key = "shells") { SectionLabel("Shells", topPadding = 8.dp, bottomPadding = 4.dp) }
                items(shells, key = { it.id }) { tab ->
                    Row(Modifier.fillMaxWidth().clickable { openShell(tab.id) }.heightIn(min = 48.dp).padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ShellIcon(ShellIcons.Prompt, null, Modifier.size(20.dp), ShellColors.TextLo)
                        Text(((vm.host(tab.hostId)?.label ?: "Shell") + " " + tab.title).trim(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        ShellySecondaryButton(newAgent, Modifier.fillMaxWidth().padding(12.dp)) {
            ShellIcon(ShellIcons.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("New agent")
        }
    }
}
