package com.shelly.app.ui.navigation

import com.shelly.app.ui.theme.ControlShape
import com.shelly.app.ui.theme.ItemGap
import com.shelly.app.ui.theme.PageGutter
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.shelly.app.ui.design.*

import android.Manifest
import com.shelly.app.ui.components.GlassSurface
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.shelly.app.ui.components.LocalDockInset
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.shelly.app.R
import com.shelly.app.data.Tunnels
import com.shelly.app.data.ConnectionBarPosition
import com.shelly.app.data.Feature
import com.shelly.app.data.WorkspaceSettings
import com.shelly.app.ui.components.LocalWorkspace
import com.shelly.app.ui.settings.FeaturesScreen
import com.shelly.app.ui.settings.BackgroundScreen
import com.shelly.app.ui.theme.BackgroundArt
import androidx.compose.runtime.DisposableEffect
import com.shelly.app.data.AppSettings
import com.shelly.app.data.Host
import com.shelly.app.ui.terminal.TerminalTab
import com.shelly.app.data.AppBackground
import com.shelly.app.data.BackgroundColor
import com.shelly.app.data.PatternSize
import com.shelly.app.data.SshTarget
import com.shelly.app.di.ServiceLocator
import com.shelly.app.di.vmFactory
import com.shelly.app.session.SessionKeeper
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.connections.ConnectionsScreen
import com.shelly.app.ui.hosts.HostEditScreen
import com.shelly.app.ui.hosts.HostsScreen
import com.shelly.app.ui.keys.KeysScreen
import com.shelly.app.ui.library.*
import com.shelly.app.ui.ai.*
import com.shelly.app.ui.settings.SettingsScreen
import com.shelly.app.ui.settings.TerminalAppearanceScreen
import com.shelly.app.ui.sftp.SftpScreen
import com.shelly.app.ui.sftp.FileSessions
import com.shelly.app.ui.sftp.Transfers
import androidx.compose.runtime.key
import com.shelly.app.ui.terminal.ConnectionHostPicker
import com.shelly.app.ui.terminal.FilesConnectionBar
import com.shelly.app.ui.terminal.TerminalChrome
import com.shelly.app.ui.terminal.WorkspaceDockItem
import com.shelly.app.ui.terminal.WorkspaceTabType
import com.shelly.app.ui.terminal.TerminalScreen
import com.shelly.app.ui.terminal.TerminalViewModel
import com.shelly.app.ui.theme.ShellColors

private const val TerminalRoute = "terminal"
private const val HostEditRoute = "host_edit?id={id}&address={address}&username={username}&port={port}"
private const val WideBreakpointDp = 600
private const val SidebarWidthDp = 840
private const val SidebarHeightDp = 480
private const val FilesRoute = "sftp"
private const val AgentRoute = "agent/{host}/{key}"
private const val HistoryRoute = "history?host={host}"

internal enum class Tab(
    val route: String, val label: String,
    private val classic: Int, private val activeClassic: Int,
) {
    Connections("connections","Home",R.drawable.ic_classic_nav_connections, R.drawable.ic_classic_nav_connections_active),
    Sessions("sessions","Sessions",R.drawable.ic_classic_nav_sessions, R.drawable.ic_classic_nav_sessions_active),
    MonitorTab("monitor","Monitor",R.drawable.ic_classic_nav_monitor, R.drawable.ic_classic_nav_monitor_active),
    Library("library","Library",R.drawable.ic_classic_nav_library, R.drawable.ic_classic_nav_library_active),
    Settings("settings", "Settings", R.drawable.ic_classic_nav_settings, R.drawable.ic_classic_nav_settings_active);

    fun artwork(selected: Boolean): Int = if (selected) activeClassic else classic
}

private fun WorkspaceSettings.visible(tab: Tab): Boolean = when (tab) {
    Tab.Connections, Tab.Settings -> true
    Tab.Sessions -> shows(Feature.Sessions)
    Tab.MonitorTab -> shows(Feature.Monitor)
    Tab.Library -> shows(Feature.Library)
}

private fun tabFor(route: String?): Tab? = when (route) {
    "library", "hosts", "keys", "snippets", "known_hosts", "recent_activity", HistoryRoute -> Tab.Library
    "monitor" -> Tab.MonitorTab
    "sessions" -> Tab.Sessions
    "connections", FilesRoute -> Tab.Connections
    "settings", "about", "features", "ai_settings", "terminal_appearance", "local_linux" -> Tab.Settings
    else -> null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNav(
    onSessionPreview: (Boolean) -> Unit = {},
    enableBiometric: ((Boolean, String?) -> Unit) -> Unit,
) {
    val nav = rememberNavController()
    androidx.activity.compose.ReportDrawn()
    val repo = ServiceLocator.repo
    val banner = LocalBanner.current
    val context = LocalContext.current
    val appContext = context.applicationContext
    val terminal: TerminalViewModel = viewModel(factory = vmFactory {
        TerminalViewModel(repo, ServiceLocator.hostTrust::confirm, SessionKeeper.disconnectRequests) {
            SessionKeeper.update(appContext, emptyList())
        }
    })
    val files: FileSessions = viewModel(factory = vmFactory { FileSessions(repo, ServiceLocator.hostTrust::confirm) })
    // Only opening or closing a preview affects navigation. Its contents belong to the Files screen.
    val activeFiles = files.active
    val previewing by remember(activeFiles) { activeFiles.preview.map { it != null }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(remember(activeFiles) { activeFiles.preview.value != null })
    val assistant: AssistantViewModel = viewModel(factory = vmFactory { AssistantViewModel(ServiceLocator.aiStore) })
    val agents: com.shelly.app.ui.agents.AgentsViewModel = viewModel(factory = vmFactory {
        com.shelly.app.ui.agents.AgentsViewModel(
            { appContext.assets.open("agents/agent.sh").bufferedReader().use { it.readText().replace("\r", "") } },
            { com.shelly.app.data.device.ssh.connect(it, ServiceLocator.hostTrust::confirm) },
            { name -> appContext.assets.open("agents/$name").bufferedReader().readText().replace("\r", "") })
    })
    val tabs by terminal.tabs.collectAsStateWithLifecycle()
    LaunchedEffect(tabs) { assistant.retainSessions(tabs) }
    fun openAssistant() {
        assistant.monitorHost=null;assistant.review.value=null
        nav.navigate(if (assistant.config.model.isBlank()) "ai_settings" else "assistant") { launchSingleTop = true }
    }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.shelly.app.ui.components.BrandIcons.warm() }
    }
    val settings by repo.settings.collectAsStateWithLifecycle()
    val hosts by repo.hosts.collectAsStateWithLifecycle()
    // Terminal-capable hosts: saved servers plus the opt-in local Alpine environment.
    val shellHosts = com.shelly.app.ui.local.rememberShellHosts(hosts, settings.workspace.localLinux)
    SaveSessions(tabs,shellHosts)
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val workspace = settings.workspace
    LaunchedEffect(workspace.sessionPreviews, tabs) {
        if (!workspace.sessionPreviews) tabs.forEach { it.clearPreview() }
    }
    val currentTab = if (route == FilesRoute && previewing) null else
        tabFor(route)?.let { if (workspace.visible(it)) it else Tab.Connections }
    val wide = LocalConfiguration.current.screenWidthDp >= WideBreakpointDp
    LaunchedEffect(shellHosts) {
        files.retain(shellHosts)
        val available = shellHosts.map { it.id }.toSet()
        terminal.tabs.value.filter { it.hostId !in available }.forEach { terminal.close(it.id) }
    }
    LaunchedEffect(hosts) { agents.useHosts(hosts) }
    LaunchedEffect(workspace.hidden) { if (!workspace.shows(Feature.Agents) && agents.alerts) agents.chooseAlerts(false) }
    fun openAgent(host: String, key: String) {
        // Going from one agent to another replaces it, so Back always leads to the list.
        nav.navigate("agent/${Uri.encode(host)}/${Uri.encode(key)}") {
            nav.currentDestination?.route?.takeIf { it == AgentRoute }?.let { popUpTo(it) { inclusive = true } }
        }
    }
    com.shelly.app.ui.agents.AgentAlertsEffect(agents, settings, entry?.arguments?.takeIf { route == AgentRoute }?.let { it.getString("host") + "/" + it.getString("key") }) { host, key -> openAgent(host, key) }
    val needsYou = agents.waiting
    var newAgent by rememberSaveable { mutableStateOf(false) }
    if (newAgent) com.shelly.app.ui.agents.NewAgent(agents, hosts, entry?.takeIf { route == AgentRoute }?.arguments?.getString("host"), { newAgent = false; agents.openWorkspace(null) },
        if (!assistant.config.enabled || !assistant.config.agent || assistant.config.model.isBlank()) null else ({ host, folder ->
            newAgent = false
            assistant.monitorHost = host
            assistant.libraryChat().apply { if (empty) agentOn = agent != null; if (draft.isBlank()) draft = "In $folder: " }
            nav.navigate("assistant") { launchSingleTop = true }
        })) { host, key -> newAgent = false; openAgent(host, key) }
    SessionNotices(tabs, shellHosts, settings, agents.background)
    // Leaving from the start screen would finish the activity and drop every shell. Keep them running instead.
    BackHandler(enabled = route == Tab.Connections.route && tabs.isNotEmpty() && settings.backgroundSessions) {
        (context as? Activity)?.moveTaskToBack(true)
    }

    fun select(tab: Tab) {
        if (!workspace.visible(tab) || tab.route == nav.currentDestination?.route) return
        nav.navigate(tab.route) {
            popUpTo(nav.graph.findStartDestination().id) { inclusive = tab == Tab.Connections }
            launchSingleTop = true
        }
    }


    fun openHost(id: String) {
        terminal.open(id)
        if (nav.currentDestination?.route == FilesRoute && nav.previousBackStackEntry?.destination?.route == TerminalRoute) {
            nav.popBackStack()
        } else nav.navigate(TerminalRoute) { launchSingleTop = true }
    }

    fun editHost(id: String? = null, target: SshTarget? = null) {
        val address = Uri.encode(target?.address.orEmpty())
        val username = Uri.encode(target?.username.orEmpty())
        nav.navigate("host_edit?id=${id.orEmpty()}&address=$address&username=$username&port=${target?.port ?: 22}")
    }

    fun openFiles(hostId: String?) {
        if (hostId != null){
            files.select(hostId)
            val cwd=tabs.find{it.id==terminal.active.value&&it.hostId==hostId}?.cwd.orEmpty()
            if(nav.currentDestination?.route==TerminalRoute && cwd.isNotEmpty() && files.active.preview.value==null &&
                runCatching {com.shelly.app.data.storage.note("follow.$hostId")=="yes"}.getOrDefault(false))files.active.open(cwd)
        }
        if (nav.currentDestination?.route == TerminalRoute && nav.previousBackStackEntry?.destination?.route == FilesRoute) {
            nav.popBackStack()
        } else nav.navigate(FilesRoute) { launchSingleTop = true }
    }

    fun showFileTab(id: String) {
        if (!files.activate(id)) return
        if (nav.currentDestination?.route == TerminalRoute &&
            nav.previousBackStackEntry?.destination?.route == FilesRoute) {
            nav.popBackStack()
        } else nav.navigate(FilesRoute) { launchSingleTop = true }
    }

    fun openNewFiles(hostId: String) {
        val cwd = if (nav.currentDestination?.route == FilesRoute) {
            files.active.location?.takeIf { it.hostId == hostId }?.folder.orEmpty()
        } else {
            terminal.tabs.value.firstOrNull { it.id == terminal.active.value && it.hostId == hostId }?.cwd.orEmpty()
        }
        files.create(hostId, cwd.takeIf { it.startsWith('/') }.orEmpty())?.let(::showFileTab)
    }

    var closeFilesTab by rememberSaveable { mutableStateOf<String?>(null) }
    fun requestCloseFiles(id: String) {
        val browser = files.open[id] ?: return
        if (browser.preview.value?.saving == true || browser.state.value.cancelable) {
            banner("Wait for the file operation or cancel it first.")
            return
        }
        if (browser.hasUnsavedFiles()) closeFilesTab = id else files.close(id)
    }

    closeFilesTab?.let { id ->
        ShellyAlert(presentation = Presentation.Destructive,
            onDismissRequest = { closeFilesTab = null },
            title = { Text("Close this files tab?") },
            text = { Text("There are unsaved edits in this tab.") },
            confirmButton = {
                ShellyTextButton({
                    closeFilesTab = null
                    val browser = files.open[id]
                    if (browser != null && browser.preview.value?.saving != true && !browser.state.value.cancelable) files.close(id)
                }) { Text("Close tab") }
            },
            dismissButton = { ShellyTextButton({ closeFilesTab = null }) { Text("Keep open") } },
        )
    }

    var sharePrompt by remember{mutableStateOf(false)}
    LaunchedEffect(Transfers.shared){sharePrompt=Transfers.shared!=null}
    if(sharePrompt) ShellyAlert(presentation = Presentation.Action, onDismissRequest={Transfers.shared=null;sharePrompt=false},title={Text("Upload shared file?")},
        text={Text("Choose a host and folder, then tap Upload shared file here.")},
        confirmButton={ShellyTextButton({sharePrompt=false;openFiles(null)}){Text("Choose folder")}},
        dismissButton={ShellyTextButton({Transfers.shared=null;sharePrompt=false}){Text("Cancel")}})
    fun openHosts() {
        val currentRoute = nav.currentDestination?.route
        if (currentRoute == "hosts") return
        if (workspace.visible(Tab.Library) && currentRoute != Tab.Library.route &&
            !nav.popBackStack(Tab.Library.route, inclusive = false)) {
            nav.navigate(Tab.Library.route) {
                popUpTo(nav.graph.findStartDestination().id)
                launchSingleTop = true
            }
        }
        nav.navigate("hosts")
    }

    // A restored back stack can refer to a tab hidden by a settings import.
    val blocked = when (route) {
        "automation" -> !workspace.visible(Tab.Library) || !workspace.shows(Feature.Automation)
        "access" -> !workspace.visible(Tab.Library)
        "recent_activity" -> !workspace.shows(Feature.RecentConnections)
        else -> Tab.entries.any { it.route == route && !workspace.visible(it) }
    }
    LaunchedEffect(route, blocked) { if (blocked) select(Tab.Connections) }

    val draftIntensity = remember { mutableStateOf<Int?>(null) }
    // Avoid drawing complex paths underneath opaque readers and the terminal WebView.
    val solid = route == TerminalRoute || route == AgentRoute || (route == FilesRoute && previewing)
    DockScaffold(
        currentTab, tabs.size, wide, ::select, workspace, waiting = needsYou,
        background = if (solid) AppBackground.Default else settings.background,
        intensity = draftIntensity.value ?: settings.backgroundIntensity,
        backgroundColor = settings.backgroundColor, patternSize = settings.patternSize,
    ) {
        val motion = settings.appMotion
        // Tabs are peers, so they fade. Detail pages keep their direction. Pages are transparent over the
        // shared background, so the page underneath clears quickly instead of showing through.
        fun enter(from: String?, to: String?, side: Int): EnterTransition = when {
            motion.scale == 0f -> EnterTransition.None
            isTab(from) && isTab(to) -> fadeIn(ShellyMotion.tabIn)
            side > 0 -> slideInHorizontally(ShellyMotion.page) { it }
            else -> slideInHorizontally(ShellyMotion.page) { -it / 4 } + fadeIn(ShellyMotion.reveal)
        }
        fun exit(from: String?, to: String?, side: Int): ExitTransition = when {
            motion.scale == 0f -> ExitTransition.None
            isTab(from) && isTab(to) -> fadeOut(ShellyMotion.tabOut)
            side > 0 -> slideOutHorizontally(ShellyMotion.page) { -it / 4 } + fadeOut(ShellyMotion.clear)
            else -> slideOutHorizontally(ShellyMotion.page) { it }
        }
        NavHost(
            nav, startDestination = Tab.Connections.route, modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds(),
            enterTransition = { enter(initialState.destination.route, targetState.destination.route, 1) },
            exitTransition = { exit(initialState.destination.route, targetState.destination.route, 1) },
            popEnterTransition = { enter(initialState.destination.route, targetState.destination.route, -1) },
            popExitTransition = { exit(initialState.destination.route, targetState.destination.route, -1) },
        ) {
            composable(Tab.Connections.route) {
                ConnectionsScreen(
                    hosts, tabs, ::openHost, terminal::close, { editHost(target = it) }, ::openFiles, ::openHosts,
                    onSnippets = { nav.navigate("snippets") }, onHistory = { nav.navigate("history") },
                    onEdit = { editHost(id = it) }, onFavorite = repo::setFavorite,
                    openFiles = files.open, onCloseFiles = ::requestCloseFiles, terminalScheme = settings.scheme,
                    onResumeFiles = ::showFileTab,
                    localLinux = shellHosts.firstOrNull { it.local },
                    onRecent = { nav.navigate("recent_activity") },
                )
            }
            composable(Tab.MonitorTab.route){ if (workspace.visible(Tab.MonitorTab)) Monitor(hosts,{editHost()},if(!assistant.config.enabled)null else {id,text->
                val c=assistant.forHost(id)
                if(c.enabled){
                    assistant.review.value=com.shelly.app.ui.ai.reviewedOutput(text)
                    assistant.monitorHost=id
                    nav.navigate("assistant")
                }
            }) }
            composable(AgentRoute) { detail ->
                val host = detail.arguments?.getString("host").orEmpty()
                val key = detail.arguments?.getString("key").orEmpty()
                androidx.compose.runtime.key(host, key) {
                    com.shelly.app.ui.agents.AgentWorkspace(agents, host, key, terminal, { nav.popBackStack() }, { openAgent(it.hostId, it.pane.key) }, { newAgent = true }, ::openHost)
                }
            }
            composable(Tab.Sessions.route) {
                var page by rememberSaveable { mutableStateOf(if (agents.watching.isEmpty()) 1 else 0) }
                val showAgents = workspace.shows(Feature.Agents)
                val segments: @Composable () -> Unit = { ShellySegments(listOf("Agents", "Shells"), page) { page = it } }
                if (page == 0 && showAgents) com.shelly.app.ui.agents.AgentInbox(agents, hosts, segments, { openAgent(it.hostId, it.pane.key) }, { session ->
                    agents.desk(session.hostId, session.pane.key).terminal = true
                    openAgent(session.hostId, session.pane.key)
                }, { newAgent = true }, { editHost() })
                else Sessions(terminal,shellHosts,tabs,rememberFileTabs(files, shellHosts),{id,folder,name->
                    openFiles(id)
                    files.active.open(folder)
                    files.active.openPreview(com.shelly.app.ui.sftp.SftpLocation(id,folder),com.shelly.app.data.RemoteFile(name,false))
                },::openHost,::openFiles,{editHost()},{nav.navigate("shortcut_editor")},
                    terminalScheme = settings.scheme, showTerminalPreviews = workspace.sessionPreviews,
                    onPreviewProtection = onSessionPreview, showFileTab = ::showFileTab, segments = segments.takeIf { showAgents })
            }
            composable("automation") {
                if (workspace.visible(Tab.Library) && workspace.shows(Feature.Automation))
                    Automation({ editHost() }) { nav.popBackStack() }
            }
            composable("access"){com.shelly.app.data.AccessPage({ editHost() }, { nav.navigate("keys") }){nav.popBackStack()}}
            composable(Tab.Library.route) {
                val keys by repo.keys.collectAsStateWithLifecycle()
                val snippets by repo.snippets.collectAsStateWithLifecycle()
                val knownHosts by repo.knownHosts.collectAsStateWithLifecycle()
                val history by repo.history.collectAsStateWithLifecycle()
                LibraryScreen(hosts.size, keys.size, snippets.size, knownHosts.size, history.size,
                    { nav.navigate("hosts") }, { nav.navigate("keys") }, { nav.navigate("snippets") },
                    { nav.navigate("known_hosts") }, { nav.navigate("recent_activity") }, { nav.navigate("history") },
                    if (assistant.config.enabled) ::openAssistant else null,{nav.navigate("access")},{nav.navigate("automation")})
            }
            composable("hosts") {
                HostsScreen(::openHost, ::openFiles, { editHost(id = it) }, { nav.navigate("history?host=${Uri.encode(it)}") },
                    onAdd = { editHost(target = it) }) { nav.popBackStack() }
            }
            composable(HistoryRoute, listOf(navArgument("host") { type = NavType.StringType; nullable = true; defaultValue = null })) { detail ->
                HistoryScreen(repo, detail.arguments?.getString("host"), onSettings = { select(Tab.Settings) }) { nav.popBackStack() }
            }
            composable("keys") { KeysScreen { nav.popBackStack() } }
            composable("snippets") { SnippetsScreen(repo) { nav.popBackStack() } }
            composable("known_hosts") { KnownHostsScreen(repo) { nav.popBackStack() } }
            composable("recent_activity") {
                RecentActivityScreen(hosts, repo, ::openHost, ::openFiles,
                    onHistory = { nav.navigate("history?host=${Uri.encode(it)}") },
                    onBack = { nav.popBackStack() })
            }
            composable(FilesRoute) {
                val browser = files.active
                val currentShell by terminal.active.collectAsStateWithLifecycle()
                val shellTabs = tabs.map { tab ->
                    key(tab) {
                        val status by tab.status.collectAsStateWithLifecycle()
                        val label = shellHosts.firstOrNull { it.id == tab.hostId }?.label ?: "Host"
                        WorkspaceDockItem(tab.id, ("$label " + tab.title).trim(), WorkspaceTabType.Terminal,
                            connected = status.connected, connecting = status.connecting)
                    }
                }
                var newTab by rememberSaveable { mutableStateOf<WorkspaceTabType?>(null) }
                newTab?.let { type ->
                    ConnectionHostPicker(type, shellHosts, onDismiss = { newTab = null }) { host ->
                        newTab = null
                        if (type == WorkspaceTabType.Terminal) {
                            terminal.create(host.id)
                            terminal.active.value?.takeIf { it != currentShell }?.let(::openHost)
                        } else openNewFiles(host.id)
                    }
                }
                val bottom = settings.workspace.connectionBarPosition == ConnectionBarPosition.Bottom
                val inset = LocalDockInset.current
                TerminalChrome(settings.workspace.connectionBarPosition,
                    Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(bottom = if (bottom) inset else 0.dp),
                    connectionBar = {
                        FilesConnectionBar(shellTabs + rememberFileTabs(files, shellHosts), files.current?.let { "Files:$it" },
                            { nav.popBackStack() }, canAdd = hosts.isNotEmpty(),
                            onSelect = { item ->
                                if (item.type == WorkspaceTabType.Terminal) openHost(item.id) else files.activate(item.id)
                            },
                            close = { requestCloseFiles(it.id) }, onNew = { newTab = it })
                    },
                    viewport = {
                        CompositionLocalProvider(LocalDockInset provides if (bottom) 0.dp else inset) {
                            key(browser) {
                                SftpScreen(browser, files::select, ::openHost, assistant = assistant, shellHere = { loc ->
                                    terminal.create(loc.hostId, folder = loc.folder)
                                    terminal.active.value?.let(::openHost)
                                }, embeddedDock = true, onHosts = ::openHosts,
                                    onMinimize = { select(Tab.Connections) }, onBack = { nav.popBackStack() })
                            }
                        }
                    },
                    shortcuts = {},
                )
            }
            composable(Tab.Settings.route) {
                val ai = assistant.config
                SettingsScreen(enableBiometric, if (ai.enabled) ai.model.ifBlank { "Choose a model" } else "Off",
                    { nav.navigate("ai_settings") }, { nav.navigate("backup") },
                    { nav.navigate("features") }, { nav.navigate("background") }, { nav.navigate("local_linux") }, { nav.navigate("about") }) {
                    nav.navigate("terminal_appearance")
                }
            }
            composable("local_linux") {
                com.shelly.app.ui.local.LocalLinuxScreen(
                    onOpen = { openHost(com.shelly.app.data.LocalLinux.HostId) },
                    closeSessions = {
                        terminal.tabs.value.filter { it.hostId == com.shelly.app.data.LocalLinux.HostId }
                            .forEach { terminal.close(it.id) }
                    },
                ) { nav.popBackStack() }
            }
            composable("background") {
                DisposableEffect(Unit) { onDispose { draftIntensity.value = null } }
                BackgroundScreen(repo, draftIntensity) { nav.popBackStack() }
            }
            composable("shortcut_editor") { com.shelly.app.ui.terminal.ShortcutEditor { nav.popBackStack() } }
            composable("agent_keys") { com.shelly.app.ui.terminal.ShortcutEditor(agents = true) { nav.popBackStack() } }
            composable("about") { com.shelly.app.ui.settings.AboutScreen { nav.popBackStack() } }
            composable("features") { FeaturesScreen({nav.navigate("shortcut_editor")}, {nav.navigate("agent_keys")}) { nav.popBackStack() } }
            composable("backup"){
                val tunnelNames = Tunnels.jobs.keys.toList()
                // Name what blocks a restore; a bare disabled button gives no way forward.
                val blockers = buildList {
                    if (tabs.isNotEmpty()) add(if (tabs.size == 1) "1 terminal session" else "${tabs.size} terminal sessions")
                    if (files.open.isNotEmpty()) add(if (files.open.size == 1) "1 Files tab" else "${files.open.size} Files tabs")
                    if (Transfers.running) add("a file transfer")
                    if (tunnelNames.isNotEmpty()) add(if (tunnelNames.size == 1) "1 SSH tunnel" else "${tunnelNames.size} SSH tunnels")
                }
                com.shelly.app.ui.settings.BackupPage(blockers){nav.popBackStack()}
            }
            composable("ai_settings") { AiSettingsScreen(assistant) { nav.popBackStack() } }
            composable("assistant") {
                if (assistant.config.enabled && assistant.config.model.isNotBlank()) {
                    LibraryAssistant(assistant, shellHosts, { nav.navigate("ai_settings") }) { nav.popBackStack() }
                } else {
                    LaunchedEffect(Unit) { nav.popBackStack() }
                }
            }
            composable("terminal_appearance") { TerminalAppearanceScreen(repo) { nav.popBackStack() } }
            composable(TerminalRoute) {
                TerminalScreen(terminal, assistant, { nav.navigate("ai_settings") },
                    files = rememberFileTabs(files, shellHosts), resumeFiles = ::showFileTab, newFiles = ::openNewFiles,
                    agents = if (workspace.shows(Feature.Agents)) agents.sessions else emptyList(), openAgent = { openAgent(it.hostId, it.pane.key) },
                    onBack = { nav.popBackStack() })
            }
            composable(HostEditRoute, listOf(
                navArgument("id") { type = NavType.StringType; defaultValue = "" },
                navArgument("address") { type = NavType.StringType; defaultValue = "" },
                navArgument("username") { type = NavType.StringType; defaultValue = "" },
                navArgument("port") { type = NavType.IntType; defaultValue = 22 },
            )) { detail ->
                val args = detail.arguments
                val target = args?.getString("address")?.takeIf(String::isNotBlank)?.let { address ->
                    SshTarget(address, args.getString("username")?.takeIf(String::isNotBlank), args.getInt("port", 22))
                }
                HostEditScreen(args?.getString("id")?.takeIf(String::isNotEmpty), target, onKeys = { nav.navigate("keys") }, onSaved = { id ->
                    nav.popBackStack()
                    if (target != null) openHost(id)
                }) { nav.popBackStack() }
            }
        }
    }
    com.shelly.app.ui.agents.ShellyAlertCards(agents) { openAgent(it.hostId, it.key) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DockScaffold(
    tab: Tab?, sessions: Int, wide: Boolean, select: (Tab) -> Unit,
    workspace: WorkspaceSettings = WorkspaceSettings(),
    background: AppBackground = AppBackground.Default,
    intensity: Int = AppBackground.InitialIntensity,
    backgroundColor: BackgroundColor = BackgroundColor.Original,
    patternSize: PatternSize = PatternSize.Medium,
    /** Agents that wait for an answer. They take the badge over. */
    waiting: Int = 0,
    content: @Composable RowScope.() -> Unit,
) {
    val destinations = Tab.entries.filter(workspace::visible)
    val badge = if (workspace.shows(Feature.SessionCount)) sessions else 0
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val keyboardOpen by remember(ime, density) {
        androidx.compose.runtime.derivedStateOf { ime.getBottom(density) > 0 }
    }
    CompositionLocalProvider(LocalWaiting provides waiting) {
    val showDock = tab != null && !wide && !keyboardOpen
    Box(Modifier.fillMaxSize()) {
        BackgroundArt(background, intensity, Modifier.matchParentSize(), color = backgroundColor, size = patternSize)
        Scaffold(
            modifier = Modifier.fillMaxSize(), containerColor = Color.Transparent,
            contentColor = ShellColors.TextHi, contentWindowInsets = WindowInsets(0),
            bottomBar = { if (tab != null && showDock) ShellDock(tab, badge, destinations, select) },
        ) { padding ->
            // Scaffold draws its bottom slot last. Keep the entire page underneath the rounded surface.
            val bottom = when {
                showDock -> padding.calculateBottomPadding()
                tab != null && wide -> WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                else -> 0.dp
            }
            CompositionLocalProvider(LocalDockInset provides bottom, LocalWorkspace provides workspace) {
                val sidebar = tab != null && wide
                val start = WindowInsets.safeDrawing.only(WindowInsetsSides.Start)
                Row(Modifier.fillMaxSize()) {
                    if (tab != null && wide) ShellySidebar(tab, badge, destinations, select)
                    // The sidebar already covers the start inset, and it stays put while the keyboard is open.
                    Row(
                        Modifier.weight(1f).fillMaxHeight()
                            .then(if (sidebar) Modifier.consumeWindowInsets(start) else Modifier)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .then(if (tab != null) Modifier.imePadding() else Modifier),
                    ) { content() }
                }
            }
        }
    }
    }
}

private val LocalWaiting = androidx.compose.runtime.compositionLocalOf { 0 }

/** Reads per-tab status here so its changes redraw one screen, not the whole navigation host. */
@Composable
private fun rememberFileTabs(files: FileSessions, shellHosts: List<Host>): List<WorkspaceDockItem> {
    return files.open.entries.mapNotNull { (id, browser) ->
        key(id) {
            val state by browser.state.collectAsStateWithLifecycle()
            val host = shellHosts.firstOrNull { it.id == state.hostId }
            host?.let {
                val folder = state.path.trimEnd('/').substringAfterLast('/').ifBlank {
                    if (state.path == "/") "/" else "Files"
                }
                WorkspaceDockItem(id, it.label + " · " + folder, WorkspaceTabType.Files,
                    connected = state.path.isNotEmpty(), connecting = state.operation != null,
                    subtitle = state.path, compactTitle = folder)
            }
        }
    }
}

/** Keeps the background service and its permission request in step with open work. Draws nothing. */
@Composable
private fun SessionNotices(tabs: List<TerminalTab>, shellHosts: List<Host>, settings: AppSettings, agentHosts: List<String>) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val sessionLabels = remember(tabs, shellHosts) {
        val byId = shellHosts.associateBy { it.id }
        tabs.mapNotNull { byId[it.hostId]?.label }
    }
    val tunnelNames=Tunnels.jobs.keys.toList()
    LaunchedEffect(sessionLabels, settings.backgroundSessions, Transfers.running,tunnelNames, agentHosts) {
        SessionKeeper.update(appContext, (if (settings.backgroundSessions) sessionLabels else emptyList())+tunnelNames.map{"Tunnel · $it"}+agentHosts.map{"Agents · $it"}+if(Transfers.running) listOf("File transfer") else emptyList())
    }
    // Ask once per launch, when the first session opens, so the background notification can be shown.
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(tabs.isNotEmpty(), settings.backgroundSessions,tunnelNames,Transfers.running, agentHosts.isNotEmpty()) {
        if ((agentHosts.isNotEmpty()||(tabs.isNotEmpty() && settings.backgroundSessions)||tunnelNames.isNotEmpty()||Transfers.running) && !askedForNotifications &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askedForNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

private fun isTab(route: String?) = Tab.entries.any { it.route == route }

/** An inset dock on phones. Wider windows use [ShellySidebar]. */
@Composable
private fun ShellDock(current: Tab, sessions: Int, destinations: List<Tab>, select: (Tab) -> Unit) {
    val insets = Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
        .padding(horizontal = PageGutter, vertical = 8.dp)
    Box(insets.fillMaxWidth(), contentAlignment = Alignment.Center) {
        GlassSurface() {
            BoxWithConstraints(Modifier.selectableGroup().padding(4.dp).fillMaxWidth()) {
                // Reflow before the longer labels are cut off at accessibility font sizes.
                val columns = if (maxWidth >= 53.dp * destinations.size * LocalDensity.current.fontScale)
                    destinations.size else if (destinations.size == 4) 2 else 3
                val selection = rememberSelection(current)
                Column(Modifier.slidingSelection(selection, ShellColors.Accent.copy(alpha = .14f), shape = RoundedCornerShape(30.dp))) {
                    for (tabs in destinations.chunked(columns)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            for (tab in tabs) {
                                val weight = if (columns == 3 && destinations.size == 5 && tab == Tab.Connections) .78f else 1f
                                DockItem(tab, current, sessions, Modifier.weight(weight).selectionItem(selection, tab), select)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Full-height navigation at the start edge: labelled rows on large tablets, a slim rail in other wide windows. */
@Composable
private fun ShellySidebar(current: Tab, sessions: Int, destinations: List<Tab>, select: (Tab) -> Unit) {
    val window = LocalConfiguration.current
    val expanded = window.screenWidthDp >= SidebarWidthDp && window.screenHeightDp >= SidebarHeightDp
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
    Row(Modifier.fillMaxHeight().background(ShellColors.Surface)) {
        BoxWithConstraints(Modifier.windowInsetsPadding(insets).width(if (expanded) 220.dp else 88.dp).fillMaxHeight()) {
            // Settings rests at the bottom when there is room and scrolls after the other items when there is not.
            val selection = rememberSelection(current)
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
                    .slidingSelection(selection, ShellColors.Accent.copy(alpha = .14f), shape = if (expanded) ControlShape else CircleShape).selectableGroup().padding(horizontal = if (expanded) 12.dp else 4.dp, vertical = if (expanded) 20.dp else 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                val item: @Composable (Tab) -> Unit = { tab ->
                    if (expanded) SidebarRow(tab, tab == current, sessions, selection, select)
                    else RailItem(tab, tab == current, sessions, selection, select)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    destinations.filter { it != Tab.Settings }.forEach { item(it) }
                }
                Box(Modifier.padding(top = 4.dp)) { item(Tab.Settings) }
            }
        }
        VerticalDivider(thickness = androidx.compose.ui.unit.Dp.Hairline, color = CardBorder)
    }
}

@Composable
private fun SidebarRow(tab: Tab, selected: Boolean, sessions: Int, selection: SlidingSelection, select: (Tab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectionItem(selection, tab).clip(ControlShape)
            .selectable(selected, role = Role.Tab, onClick = { select(tab) })
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap),
    ) {
        Icon(painterResource(tab.artwork(selected)), null, Modifier.size(23.dp),
            tint = if (selected) ShellColors.Accent else ShellColors.TextLo)
        Text(tab.label, Modifier.weight(1f), color = if (selected) ShellColors.Accent else ShellColors.TextHi,
            style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
        if (tab == Tab.Sessions && (sessions > 0 || LocalWaiting.current > 0)) SessionBadge(sessions)
    }
}

@Composable
private fun RailItem(tab: Tab, selected: Boolean, sessions: Int, selection: SlidingSelection, select: (Tab) -> Unit) {
    val tint = if (selected) ShellColors.Accent else ShellColors.TextLo
    Column(
        Modifier.fillMaxWidth().clip(ControlShape)
            .selectable(selected, role = Role.Tab, onClick = { select(tab) })
            .heightIn(min = 56.dp).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        BadgedBox(badge = {
            if (tab == Tab.Sessions && (sessions > 0 || LocalWaiting.current > 0)) SessionBadge(sessions, Modifier.offset(x = (-12).dp, y = 4.dp))
        }) {
            Box(Modifier.size(56.dp, 32.dp).selectionItem(selection, tab), contentAlignment = Alignment.Center) {
                Icon(painterResource(tab.artwork(selected)), null, Modifier.size(23.dp), tint = tint)
            }
        }
        Text(tab.label, color = tint, style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SessionBadge(sessions: Int, modifier: Modifier = Modifier) {
    val waiting = LocalWaiting.current
    val count = if (waiting > 0) waiting else sessions
    Badge(modifier.semantics {
        contentDescription = if (waiting == 1) "1 agent needs you" else if (waiting > 1) "$waiting agents need you"
            else if (sessions == 1) "1 open session" else "$sessions open sessions"
    }, containerColor = if (waiting > 0) ShellColors.Amber else ShellColors.Accent, contentColor = ShellColors.Ink) { Text(count.toString()) }
}

@Composable
private fun DockItem(tab: Tab, current: Tab, sessions: Int, modifier: Modifier, select: (Tab) -> Unit) {
    val selected = tab == current
    val tint = if (selected) ShellColors.Accent else ShellColors.TextLo
    Column(
        modifier.clip(RoundedCornerShape(30.dp))
            .selectable(selected, role = Role.Tab, onClick = { select(tab) })
            .heightIn(min = 60.dp).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        BadgedBox(badge = {
            if (tab == Tab.Sessions && (sessions > 0 || LocalWaiting.current > 0)) SessionBadge(sessions, Modifier.offset(x = (-4).dp, y = 3.dp))
        }) {
            Box(Modifier.size(48.dp, 30.dp), contentAlignment = Alignment.Center) {
                Icon(painterResource(tab.artwork(selected)), null, Modifier.size(23.dp), tint = tint)
            }
        }
        Text(tab.label, color = tint, style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}
