package com.shelly.app.ui.navigation

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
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
import com.shelly.app.data.Feature
import com.shelly.app.data.WorkspaceSettings
import com.shelly.app.ui.components.LocalWorkspace
import com.shelly.app.ui.settings.FeaturesScreen
import com.shelly.app.ui.settings.BackgroundScreen
import com.shelly.app.ui.theme.BackgroundArt
import com.shelly.app.data.AppBackground
import com.shelly.app.data.SshTarget
import com.shelly.app.di.ServiceLocator
import com.shelly.app.di.vmFactory
import com.shelly.app.session.SessionKeeper
import com.shelly.app.ui.components.BrandMark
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
import com.shelly.app.ui.terminal.TerminalScreen
import com.shelly.app.ui.terminal.TerminalViewModel
import com.shelly.app.ui.theme.ShellColors

private const val TerminalRoute = "terminal"
private const val HostEditRoute = "host_edit?id={id}&address={address}&username={username}&port={port}"
private const val WideBreakpointDp = 600
private const val FilesRoute = "sftp"
private const val HistoryRoute = "history?host={host}"

internal enum class Tab(val route: String, val label: String, val icon: Int, val activeIcon: Int) {
    Connections("connections","Home",R.drawable.ic_nav_connections, R.drawable.ic_nav_connections_active),
    Sessions("sessions","Sessions",R.drawable.ic_nav_sessions, R.drawable.ic_nav_sessions_active),
    MonitorTab("monitor","Monitor",R.drawable.ic_nav_monitor, R.drawable.ic_nav_monitor_active),
    Library("library","Library",R.drawable.ic_nav_library, R.drawable.ic_nav_library_active),
    Settings("settings", "Settings", R.drawable.ic_nav_settings, R.drawable.ic_nav_settings_active),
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
    "settings", "features", "ai_settings", "terminal_appearance" -> Tab.Settings
    else -> null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNav(enableBiometric: ((Boolean, String?) -> Unit) -> Unit) {
    val nav = rememberNavController()
    val repo = ServiceLocator.repo
    val context = LocalContext.current
    val appContext = context.applicationContext
    val terminal: TerminalViewModel = viewModel(factory = vmFactory {
        TerminalViewModel(repo, ServiceLocator.hostTrust::confirm, SessionKeeper.disconnectRequests) {
            SessionKeeper.update(appContext, emptyList())
        }
    })
    val files: FileSessions = viewModel(factory = vmFactory { FileSessions(repo, ServiceLocator.hostTrust::confirm) })
    val filePreview by files.active.preview.collectAsStateWithLifecycle()
    val assistant: AssistantViewModel = viewModel(factory = vmFactory { AssistantViewModel(ServiceLocator.aiStore) })
    val tabs by terminal.tabs.collectAsStateWithLifecycle()
    LaunchedEffect(tabs) { assistant.retainSessions(tabs) }
    fun openAssistant() {
        assistant.monitorHost=null;assistant.review.value=null
        nav.navigate(if (assistant.config.model.isBlank()) "ai_settings" else "assistant") { launchSingleTop = true }
    }
    val settings by repo.settings.collectAsStateWithLifecycle()
    val hosts by repo.hosts.collectAsStateWithLifecycle()
    SaveSessions(tabs,hosts)
    val keys by repo.keys.collectAsStateWithLifecycle()
    val snippets by repo.snippets.collectAsStateWithLifecycle()
    val knownHosts by repo.knownHosts.collectAsStateWithLifecycle()
    val history by repo.history.collectAsStateWithLifecycle()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val workspace = settings.workspace
    val currentTab = if (route == FilesRoute && filePreview != null) null else
        tabFor(route)?.let { if (workspace.visible(it)) it else Tab.Connections }
    val wide = LocalConfiguration.current.screenWidthDp >= WideBreakpointDp
    LaunchedEffect(hosts) {
        files.retain(hosts)
        val available = hosts.map { it.id }.toSet()
        terminal.tabs.value.filter { it.hostId !in available }.forEach { terminal.close(it.id) }
    }
    val sessionLabels = remember(tabs, hosts) {
        val byId = hosts.associateBy { it.id }
        tabs.mapNotNull { byId[it.hostId]?.label }
    }
    val tunnelNames=Tunnels.jobs.keys.toList()
    LaunchedEffect(sessionLabels, settings.backgroundSessions, Transfers.running,tunnelNames) {
        SessionKeeper.update(appContext, (if (settings.backgroundSessions) sessionLabels else emptyList())+tunnelNames.map{"Tunnel · $it"}+if(Transfers.running) listOf("File transfer") else emptyList())
    }
    // Ask once per launch, when the first session opens, so the background notification can be shown.
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(tabs.isNotEmpty(), settings.backgroundSessions,tunnelNames,Transfers.running) {
        if (((tabs.isNotEmpty() && settings.backgroundSessions)||tunnelNames.isNotEmpty()||Transfers.running) && !askedForNotifications &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askedForNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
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
            if(route==TerminalRoute && cwd.isNotEmpty() && files.active.preview.value==null &&
                runCatching {com.shelly.app.data.storage.note("follow.$hostId")=="yes"}.getOrDefault(false))files.active.open(cwd)
        }
        if (nav.currentDestination?.route == TerminalRoute && nav.previousBackStackEntry?.destination?.route == FilesRoute) {
            nav.popBackStack()
        } else nav.navigate(FilesRoute) { launchSingleTop = true }
    }

    var sharePrompt by remember{mutableStateOf(false)}
    LaunchedEffect(Transfers.shared){sharePrompt=Transfers.shared!=null}
    if(sharePrompt) AlertDialog(onDismissRequest={Transfers.shared=null;sharePrompt=false},title={Text("Upload shared file?")},
        text={Text("Choose a host and folder, then tap Upload shared file here.")},
        confirmButton={TextButton({sharePrompt=false;openFiles(null)}){Text("Choose folder")}},
        dismissButton={TextButton({Transfers.shared=null;sharePrompt=false}){Text("Cancel")}})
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

    val draftIntensity = remember(route) { mutableStateOf<Int?>(null) }
    // Avoid drawing complex paths underneath opaque readers and the terminal WebView.
    val solid = route == TerminalRoute || (route == FilesRoute && filePreview != null)
    DockScaffold(
        currentTab, tabs.size, wide, ::select, workspace,
        background = if (solid) AppBackground.Default else settings.background,
        intensity = draftIntensity.value ?: settings.backgroundIntensity,
    ) {
        NavHost(
            nav, startDestination = Tab.Connections.route, modifier = Modifier.weight(1f).fillMaxHeight(),
            enterTransition = { enterForward(initialState.destination.route, targetState.destination.route) },
            exitTransition = { exitForward(initialState.destination.route, targetState.destination.route) },
            popEnterTransition = { enterBack(initialState.destination.route, targetState.destination.route) },
            popExitTransition = { exitBack(initialState.destination.route, targetState.destination.route) },
        ) {
            composable(Tab.Connections.route) {
                ConnectionsScreen(
                    hosts, tabs, ::openHost, terminal::close, { editHost(target = it) }, ::openFiles, ::openHosts,
                    onSnippets = { nav.navigate("snippets") }, onHistory = { nav.navigate("history") },
                    onEdit = { editHost(id = it) }, onFavorite = repo::setFavorite,
                    openFiles = files.open, onCloseFiles = files::close,
                )
            }
            composable(Tab.MonitorTab.route){ if (workspace.visible(Tab.MonitorTab)) Monitor(hosts,{editHost()},if(!assistant.config.enabled)null else {id,text->
                val c=assistant.forHost(id)
                if(c.enabled){
                    assistant.review.value=text
                    assistant.monitorHost=id
                    nav.navigate("assistant")
                }
            }) }
            composable(Tab.Sessions.route) {
                Sessions(terminal,hosts,tabs,files.open.keys.toList(),{id,folder,name->
                    openFiles(id)
                    files.active.open(folder)
                    files.active.openPreview(com.shelly.app.ui.sftp.SftpLocation(id,folder),com.shelly.app.data.RemoteFile(name,false))
                },::openHost,::openFiles,{editHost()},{nav.navigate("shortcut_editor")})
            }
            composable("automation") {
                if (workspace.visible(Tab.Library) && workspace.shows(Feature.Automation))
                    Automation({ editHost() }) { nav.popBackStack() }
            }
            composable("access"){com.shelly.app.data.AccessPage({ editHost() }, { nav.navigate("keys") }){nav.popBackStack()}}
            composable(Tab.Library.route) {
                LibraryScreen(hosts.size, keys.size, snippets.size, knownHosts.size, history.size,
                    { nav.navigate("hosts") }, { nav.navigate("keys") }, { nav.navigate("snippets") },
                    { nav.navigate("known_hosts") }, { nav.navigate("recent_activity") }, { nav.navigate("history") },
                    if (assistant.config.enabled) ::openAssistant else null,{nav.navigate("access")},{nav.navigate("automation")})
            }
            composable("hosts") {
                HostsScreen(::openHost, ::openFiles, { editHost(id = it) }, { nav.navigate("history?host=${Uri.encode(it)}") }) { nav.popBackStack() }
            }
            composable(HistoryRoute, listOf(navArgument("host") { type = NavType.StringType; nullable = true; defaultValue = null })) { detail ->
                HistoryScreen(repo, detail.arguments?.getString("host"), onSettings = { select(Tab.Settings) }) { nav.popBackStack() }
            }
            composable("keys") { KeysScreen { nav.popBackStack() } }
            composable("snippets") { SnippetsScreen(repo) { nav.popBackStack() } }
            composable("known_hosts") { KnownHostsScreen(repo) { nav.popBackStack() } }
            composable("recent_activity") { RecentActivityScreen(hosts, ::openHost) { nav.popBackStack() } }
            composable(FilesRoute) {
                val browser = files.active
                key(browser) {
                    SftpScreen(browser, files::select, ::openHost, assistant=assistant, shellHere={loc->
                        terminal.create(loc.hostId,folder=loc.folder)
                        terminal.active.value?.let(::openHost)
                    }, onHosts = ::openHosts,
                        onMinimize = { select(Tab.Connections) }, onBack = { nav.popBackStack() })
                }
            }
            composable(Tab.Settings.route) {
                val ai = assistant.config
                SettingsScreen(enableBiometric, if (ai.enabled) ai.model.ifBlank { "Choose a model" } else "Off",
                    { nav.navigate("ai_settings") }, { nav.navigate("backup") },
                    { nav.navigate("features") }, { nav.navigate("background") }) { nav.navigate("terminal_appearance") }
            }
            composable("background") {
                BackgroundScreen(repo, draftIntensity) { nav.popBackStack() }
            }
            composable("shortcut_editor") { com.shelly.app.ui.terminal.ShortcutEditor { nav.popBackStack() } }
            composable("features") { FeaturesScreen({nav.navigate("shortcut_editor")}) { nav.popBackStack() } }
            composable("backup"){com.shelly.app.ui.settings.BackupPage(tabs.isNotEmpty()||files.open.isNotEmpty()||Transfers.running||tunnelNames.isNotEmpty()){nav.popBackStack()}}
            composable("ai_settings") { AiSettingsScreen(assistant) { nav.popBackStack() } }
            composable("assistant") {
                if (assistant.config.enabled && assistant.config.model.isNotBlank()) {
                    LibraryAssistant(assistant, { nav.navigate("ai_settings") }) { nav.popBackStack() }
                } else {
                    LaunchedEffect(Unit) { nav.popBackStack() }
                }
            }
            composable("terminal_appearance") { TerminalAppearanceScreen(repo) { nav.popBackStack() } }
            composable(TerminalRoute) { TerminalScreen(terminal, assistant, { nav.navigate("ai_settings") }, ::openFiles) { nav.popBackStack() } }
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DockScaffold(
    tab: Tab?, sessions: Int, wide: Boolean, select: (Tab) -> Unit,
    workspace: WorkspaceSettings = WorkspaceSettings(),
    background: AppBackground = AppBackground.Default,
    intensity: Int = AppBackground.InitialIntensity,
    content: @Composable RowScope.() -> Unit,
) {
    val destinations = Tab.entries.filter(workspace::visible)
    val badge = if (workspace.shows(Feature.SessionCount)) sessions else 0
    val showDock = tab != null && !wide && !WindowInsets.isImeVisible
    Box(Modifier.fillMaxSize()) {
        BackgroundArt(background, intensity, Modifier.matchParentSize())
        Scaffold(
            modifier = Modifier.fillMaxSize(), containerColor = Color.Transparent,
            contentColor = ShellColors.TextHi, contentWindowInsets = WindowInsets(0),
            bottomBar = { if (tab != null && showDock) ShellDock(tab, badge, false, destinations, select, background == AppBackground.AuroraGlow) },
        ) { padding ->
            // Scaffold draws its bottom slot last. Keep the entire page underneath the rounded surface.
            val bottom = when {
                showDock -> padding.calculateBottomPadding()
                tab != null && wide -> WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                else -> 0.dp
            }
            CompositionLocalProvider(LocalDockInset provides bottom, LocalWorkspace provides workspace) {
                Row(
                    Modifier.fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .then(if (tab != null) Modifier.imePadding() else Modifier),
                ) {
                    if (tab != null && wide) ShellDock(tab, badge, true, destinations, select)
                    content()
                }
            }
        }
    }
}

private fun isTopLevel(route: String?) = Tab.entries.any { it.route == route }

// Tabs switch immediately. Detail screens use a short directional transition.
// The terminal hosts a WebView, so it swaps instantly instead of animating a heavy surface.
private val EaseOut = CubicBezierEasing(.23f, 1f, .32f, 1f)
private val FadeIn = tween<Float>(125, easing = EaseOut)
private val FadeOut = tween<Float>(90, easing = EaseOut)
private val Slide = tween<androidx.compose.ui.unit.IntOffset>(145, easing = EaseOut)

private fun swapsInstantly(from: String?, to: String?) =
    from == TerminalRoute || to == TerminalRoute || (isTopLevel(from) && isTopLevel(to))

private fun enterForward(from: String?, to: String?): EnterTransition = when {
    swapsInstantly(from, to) -> EnterTransition.None
    else -> fadeIn(FadeIn) + slideInHorizontally(Slide) { it / 10 }
}

private fun exitForward(from: String?, to: String?): ExitTransition = when {
    swapsInstantly(from, to) -> ExitTransition.None
    else -> fadeOut(FadeOut) + slideOutHorizontally(Slide) { -it / 10 }
}

private fun enterBack(from: String?, to: String?): EnterTransition = when {
    swapsInstantly(from, to) -> EnterTransition.None
    else -> fadeIn(FadeIn) + slideInHorizontally(Slide) { -it / 10 }
}

private fun exitBack(from: String?, to: String?): ExitTransition = when {
    swapsInstantly(from, to) -> ExitTransition.None
    else -> fadeOut(FadeOut) + slideOutHorizontally(Slide) { it / 10 }
}

/** An inset dock on phones and a scrollable rail in short landscape windows. */
@Composable
private fun ShellDock(current: Tab, sessions: Int, wide: Boolean, destinations: List<Tab>, select: (Tab) -> Unit, glow: Boolean = false) {
    // Preserve the lower arc of Aurora around the opaque dock.
    val edge = ShellColors.Ink.copy(alpha = if (glow) .22f else 1f)
    val insets = if (wide) {
        Modifier.systemBarsPadding().padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
    } else {
        Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, edge.copy(alpha = edge.alpha * .88f), edge)))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    }
    Box(insets.then(if (wide) Modifier.fillMaxHeight() else Modifier.fillMaxWidth()), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(36.dp), color = ShellColors.Surface,
            border = BorderStroke(1.dp, ShellColors.Outline), shadowElevation = 0.dp,
        ) {
            val group = Modifier.selectableGroup().padding(4.dp)
            if (wide) {
                Column(
                    group.width(88.dp).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BrandMark(Modifier.padding(vertical = 10.dp), size = 36.dp)
                    destinations.forEach { tab ->
                        DockItem(tab, current, sessions, Modifier.fillMaxWidth(), select)
                    }
                }
            } else {
                BoxWithConstraints(group.fillMaxWidth()) {
                    // Reflow before the longer labels are cut off at accessibility font sizes.
                    val columns = if (maxWidth >= 53.dp * destinations.size * LocalDensity.current.fontScale)
                        destinations.size else if (destinations.size == 4) 2 else 3
                    Column {
                        for (tabs in destinations.chunked(columns)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                for (tab in tabs) {
                                    val weight = if (columns == 3 && destinations.size == 5 && tab == Tab.Connections) .78f else 1f
                                    DockItem(tab, current, sessions, Modifier.weight(weight), select)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockItem(tab: Tab, current: Tab, sessions: Int, modifier: Modifier, select: (Tab) -> Unit) {
    val selected = tab == current
    val background by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, tween(130, easing = EaseOut), label = "Tab surface",
    )
    val tint = if (selected) ShellColors.Accent else ShellColors.TextLo
    Column(
        modifier.clip(RoundedCornerShape(28.dp))
            .selectable(selected, role = Role.Tab, onClick = { select(tab) })
            .heightIn(min = 60.dp).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        BadgedBox(badge = {
            if (tab == Tab.Sessions && sessions > 0) {
                Badge(Modifier.offset(x = (-4).dp, y = 3.dp).semantics { contentDescription = if (sessions == 1) "1 open session" else "$sessions open sessions" },
                    containerColor = ShellColors.Accent, contentColor = ShellColors.Ink) { Text(sessions.toString()) }
            }
        }) {
            Box(Modifier.size(52.dp, 30.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(if (selected) tab.activeIcon else tab.icon), null, Modifier.size(23.dp), tint = tint)
            }
        }
        Text(tab.label, color = tint, style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}
