package com.shelly.app.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import com.shelly.app.session.SessionKeeper
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import android.net.Uri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shelly.app.data.SshTarget
import com.shelly.app.di.ServiceLocator
import com.shelly.app.di.vmFactory
import androidx.navigation.navArgument
import com.shelly.app.R
import com.shelly.app.ui.components.BrandMark
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.connections.ConnectionsScreen
import com.shelly.app.ui.library.*
import com.shelly.app.ui.hosts.HostEditScreen
import com.shelly.app.ui.hosts.HostsScreen
import com.shelly.app.ui.keys.KeysScreen
import com.shelly.app.ui.settings.SettingsScreen
import com.shelly.app.ui.settings.TerminalAppearanceScreen
import com.shelly.app.ui.sftp.SftpScreen
import com.shelly.app.ui.terminal.TerminalScreen
import com.shelly.app.ui.terminal.TerminalViewModel
import com.shelly.app.ui.theme.ShellColors

private const val TerminalRoute = "terminal"
private const val HostEditRoute = "host_edit?id={id}&address={address}&username={username}&port={port}"
private const val WideBreakpointDp = 600
private const val HistoryRoute = "history?host={host}"

private enum class Tab(val route: String, val label: String, val icon: Int) {
    Library("library", "Library", R.drawable.ic_nav_library),
    Connections("connections", "Connections", R.drawable.ic_nav_connections),
    Settings("settings", "Settings", R.drawable.ic_nav_settings),
}

private fun tabFor(route: String?): Tab? = when (route) {
    "library", "hosts", "keys", "snippets", "known_hosts", "recent_activity", HistoryRoute -> Tab.Library
    "connections", "sftp" -> Tab.Connections
    "settings", "terminal_appearance" -> Tab.Settings
    else -> null
}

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
    val tabs by terminal.tabs.collectAsStateWithLifecycle()
    val settings by repo.settings.collectAsStateWithLifecycle()
    val hosts by repo.hosts.collectAsStateWithLifecycle()
    val keys by repo.keys.collectAsStateWithLifecycle()
    val snippets by repo.snippets.collectAsStateWithLifecycle()
    val knownHosts by repo.knownHosts.collectAsStateWithLifecycle()
    val history by repo.history.collectAsStateWithLifecycle()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val currentTab = tabFor(route)
    val wide = LocalConfiguration.current.screenWidthDp >= WideBreakpointDp
    LaunchedEffect(hosts) {
        val available = hosts.map { it.id }.toSet()
        terminal.tabs.value.filter { it.id !in available }.forEach { terminal.close(it.id) }
    }
    val sessionLabels = remember(tabs, hosts) {
        val byId = hosts.associateBy { it.id }
        tabs.mapNotNull { byId[it.id]?.label }
    }
    LaunchedEffect(sessionLabels, settings.backgroundSessions) {
        SessionKeeper.update(appContext, if (settings.backgroundSessions) sessionLabels else emptyList())
    }
    // Ask once per launch, when the first session opens, so the background notification can be shown.
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(tabs.isNotEmpty(), settings.backgroundSessions) {
        if (tabs.isNotEmpty() && settings.backgroundSessions && !askedForNotifications &&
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
        if (tab.route == nav.currentDestination?.route) return
        nav.navigate(tab.route) {
            popUpTo(nav.graph.findStartDestination().id) { inclusive = tab == Tab.Connections }
            launchSingleTop = true
        }
    }


    fun openHost(id: String) {
        terminal.open(id)
        nav.navigate(TerminalRoute) { launchSingleTop = true }
    }

    fun editHost(id: String? = null, target: SshTarget? = null) {
        val address = Uri.encode(target?.address.orEmpty())
        val username = Uri.encode(target?.username.orEmpty())
        nav.navigate("host_edit?id=${id.orEmpty()}&address=$address&username=$username&port=${target?.port ?: 22}")
    }

    fun openHosts() {
        val currentRoute = nav.currentDestination?.route
        if (currentRoute == "hosts") return
        if (currentRoute != Tab.Library.route && !nav.popBackStack(Tab.Library.route, inclusive = false)) {
            nav.navigate(Tab.Library.route) {
                popUpTo(nav.graph.findStartDestination().id)
                launchSingleTop = true
            }
        }
        nav.navigate("hosts")
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(), containerColor = ShellColors.Ink, contentWindowInsets = WindowInsets(0),
        bottomBar = { if (currentTab != null && !wide) ShellNavigationBar(currentTab.route, ::select) },
    ) { padding ->
        Row(
            Modifier.padding(padding).consumeWindowInsets(padding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .fillMaxSize(),
        ) {
            if (currentTab != null && wide) {
                ShellNavigationRail(currentTab.route, ::select)
                VerticalDivider(color = CardBorder)
            }
            NavHost(
                nav, startDestination = Tab.Connections.route, modifier = Modifier.weight(1f).fillMaxHeight(),
                enterTransition = { enterForward(initialState.destination.route, targetState.destination.route) },
                exitTransition = { exitForward(initialState.destination.route, targetState.destination.route) },
                popEnterTransition = { enterBack(initialState.destination.route, targetState.destination.route) },
                popExitTransition = { exitBack(initialState.destination.route, targetState.destination.route) },
            ) {
                composable(Tab.Connections.route) {
                    ConnectionsScreen(hosts, terminal, ::openHost, { editHost(target = it) }, { nav.navigate("sftp") }, ::openHosts)
                }
                composable(Tab.Library.route) {
                    LibraryScreen(hosts.size, keys.size, snippets.size, knownHosts.size, history.size,
                        { nav.navigate("hosts") }, { nav.navigate("keys") }, { nav.navigate("snippets") },
                        { nav.navigate("known_hosts") }, { nav.navigate("recent_activity") }, { nav.navigate("history") })
                }
                composable("hosts") {
                    HostsScreen(::openHost, { editHost(id = it) }, { nav.navigate("history?host=${Uri.encode(it)}") }) { nav.popBackStack() }
                }
                composable(HistoryRoute, listOf(navArgument("host") { type = NavType.StringType; nullable = true; defaultValue = null })) { detail ->
                    HistoryScreen(repo, detail.arguments?.getString("host"), onSettings = { select(Tab.Settings) }) { nav.popBackStack() }
                }
                composable("keys") { KeysScreen { nav.popBackStack() } }
                composable("snippets") { SnippetsScreen(repo) { nav.popBackStack() } }
                composable("known_hosts") { KnownHostsScreen(repo) { nav.popBackStack() } }
                composable("recent_activity") { RecentActivityScreen(hosts, ::openHost) { nav.popBackStack() } }
                composable("sftp") { SftpScreen(onHosts = ::openHosts, onBack = { nav.popBackStack() }) }
                composable(Tab.Settings.route) { SettingsScreen(enableBiometric) { nav.navigate("terminal_appearance") } }
                composable("terminal_appearance") { TerminalAppearanceScreen(repo) { nav.popBackStack() } }
                composable(TerminalRoute) { TerminalScreen(terminal) { nav.popBackStack() } }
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
                    HostEditScreen(args?.getString("id")?.takeIf(String::isNotEmpty), target, onSaved = { id ->
                        nav.popBackStack()
                        if (target != null) openHost(id)
                    }) { nav.popBackStack() }
                }
            }
        }
    }
}

private fun isTopLevel(route: String?) = Tab.entries.any { it.route == route }

// Tabs switch immediately. Detail screens use a short directional transition.
// The terminal hosts a WebView, so it swaps instantly instead of animating a heavy surface.
private val FadeIn = tween<Float>(125, easing = LinearOutSlowInEasing)
private val FadeOut = tween<Float>(90, easing = FastOutLinearInEasing)
private val Slide = tween<androidx.compose.ui.unit.IntOffset>(145, easing = FastOutSlowInEasing)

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

@Composable
private fun ShellNavigationBar(route: String?, select: (Tab) -> Unit) {
    Column {
        HorizontalDivider(color = CardBorder)
        NavigationBar(containerColor = ShellColors.Surface, contentColor = ShellColors.TextLo, tonalElevation = 0.dp) {
            Tab.entries.forEach { tab ->
                val selected = tab.route == route
                NavigationBarItem(
                    selected = selected,
                    onClick = { select(tab) },
                    icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                    label = { NavigationLabel(tab, selected) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = ShellColors.Accent, selectedTextColor = ShellColors.Accent,
                        indicatorColor = ShellColors.AccentSurface,
                        unselectedIconColor = ShellColors.TextLo, unselectedTextColor = ShellColors.TextLo,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ShellNavigationRail(route: String?, select: (Tab) -> Unit) {
    NavigationRail(
        containerColor = ShellColors.Surface,
        header = { BrandMark(Modifier.padding(vertical = 12.dp), size = 36.dp) },
    ) {
        Tab.entries.forEach { tab ->
            val selected = tab.route == route
            NavigationRailItem(
                selected = selected,
                onClick = { select(tab) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { NavigationLabel(tab, selected) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = ShellColors.Accent, selectedTextColor = ShellColors.Accent,
                    indicatorColor = ShellColors.AccentSurface,
                    unselectedIconColor = ShellColors.TextLo, unselectedTextColor = ShellColors.TextLo,
                ),
            )
        }
    }
}

@Composable
private fun NavigationLabel(tab: Tab, selected: Boolean) {
    Text(tab.label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
}
