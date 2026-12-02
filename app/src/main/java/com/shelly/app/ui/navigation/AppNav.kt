package com.shelly.app.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.hosts.HostEditScreen
import com.shelly.app.ui.hosts.HostsScreen
import com.shelly.app.ui.keys.KeysScreen
import com.shelly.app.ui.settings.SettingsScreen
import com.shelly.app.ui.sftp.SftpScreen
import com.shelly.app.ui.terminal.TerminalScreen
import com.shelly.app.ui.theme.ShellColors

private const val TerminalRoute = "terminal/{id}"

private enum class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Hosts("hosts", "Hosts", Icons.Outlined.Dns, Icons.Rounded.Dns),
    Sftp("sftp", "SFTP", Icons.Outlined.FolderOpen, Icons.Rounded.Folder),
    Keys("keys", "Keys", Icons.Outlined.VpnKey, Icons.Rounded.VpnKey),
    Settings("settings", "Settings", Icons.Outlined.Settings, Icons.Rounded.Settings),
}

@Composable
fun AppNav(enableBiometric: ((Boolean, String?) -> Unit) -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    fun select(tab: Tab) {
        if (tab.route == route) return
        nav.navigate(tab.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ShellColors.Ink,
        contentWindowInsets = WindowInsets(0),
        bottomBar = { if (isTopLevel(route)) ShellNavigation(route, ::select) },
    ) { padding ->
        NavHost(
            nav, startDestination = Tab.Hosts.route, modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = {
                if (initialState.destination.route == TerminalRoute || targetState.destination.route == TerminalRoute ||
                    (isTopLevel(initialState.destination.route) && isTopLevel(targetState.destination.route))) {
                    EnterTransition.None
                } else {
                    fadeIn(tween(125, easing = FastOutSlowInEasing), initialAlpha = .78f)
                }
            },
            exitTransition = { ExitTransition.None },
        ) {
            composable(Tab.Hosts.route) {
                TabPane { HostsScreen(onConnect = { nav.navigate("terminal/$it") }, onEdit = { nav.navigate("host_edit?id=${it.orEmpty()}") }) }
            }
            composable(Tab.Sftp.route) { TabPane { SftpScreen(onHosts = { select(Tab.Hosts) }) } }
            composable(Tab.Keys.route) { TabPane { KeysScreen() } }
            composable(Tab.Settings.route) { TabPane { SettingsScreen(enableBiometric) } }
            composable(TerminalRoute, listOf(navArgument("id") { type = NavType.StringType })) { detail ->
                TerminalScreen(detail.arguments!!.getString("id")!!) { nav.popBackStack() }
            }
            composable("host_edit?id={id}", listOf(navArgument("id") {
                type = NavType.StringType
                defaultValue = ""
            })) { detail ->
                TabPane {
                    HostEditScreen(detail.arguments?.getString("id")?.takeIf(String::isNotEmpty)) { nav.popBackStack() }
                }
            }
        }
    }
}

private fun isTopLevel(route: String?) = Tab.entries.any { it.route == route }

@Composable
private fun TabPane(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 680.dp).fillMaxSize()) { content() }
    }
}

@Composable
private fun ShellNavigation(route: String?, select: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(ShellColors.Surface).navigationBarsPadding()) {
        HorizontalDivider(color = CardBorder)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(Modifier.widthIn(max = 680.dp).fillMaxWidth().selectableGroup().padding(horizontal = 12.dp, vertical = 5.dp)) {
                Tab.entries.forEach { tab ->
                    val selected = tab.route == route
                    val tint = if (selected) ShellColors.Accent else ShellColors.TextLo
                    val indicator = animateColorAsState(
                        if (selected) ShellColors.AccentSurface else Color.Transparent,
                        animationSpec = tween(100), label = "tab indicator",
                    )
                    Column(
                        Modifier.weight(1f).heightIn(min = 58.dp).clip(MaterialTheme.shapes.medium)
                            .selectable(selected, interactionSource = null, indication = null, role = Role.Tab,
                                onClick = { select(tab) })
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        Box(
                            Modifier.size(53.dp, 29.dp).drawBehind {
                                drawRoundRect(indicator.value, cornerRadius = CornerRadius(size.height / 2f))
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(if (selected) tab.selectedIcon else tab.icon, null, Modifier.size(19.dp), tint = tint)
                        }
                        Text(tab.label, color = tint, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

