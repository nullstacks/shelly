package com.shelly.app.ui.settings

import com.shelly.app.ui.design.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Feature
import com.shelly.app.data.Tunnels
import com.shelly.app.data.WorkspaceSettings
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.components.ChoiceMenu
import com.shelly.app.ui.theme.*

private typealias EditWorkspace = ((WorkspaceSettings) -> WorkspaceSettings) -> Unit

@Composable
internal fun FeaturesScreen(onKeys:()->Unit,onAgentKeys:()->Unit,back: () -> Unit) {
    val repo = ServiceLocator.repo
    val prefs = LocalWorkspace.current
    var page by rememberSaveable { mutableIntStateOf(0) }
    var reset by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val edit: EditWorkspace = { change ->
        val settings = repo.settings.value
        runCatching { repo.updateSettings(settings.copy(workspace = change(settings.workspace))) }
            .onFailure { error = true }
    }
    val positions = List(3) { rememberScrollState() }
    ConstrainedContent(Modifier.statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                WorkspaceBack(back)
                Text("Features & navigation", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                ShellyIconButton({ reset = true }, enabled = prefs != WorkspaceSettings()) {
                    ShellIcon(ShellIcons.Restart, "Reset feature settings")
                }
            }
            Column(Modifier.padding(horizontal = PageGutter)) {
                Row(
                    Modifier.fillMaxWidth().selectableGroup().background(ShellColors.Surface, ControlShape).padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf("Features", "Shortcuts", "Defaults").forEachIndexed { i, label ->
                        val selected = i == page
                        Box(
                            Modifier.weight(1f).clip(ControlShape)
                                .then(if (selected) Modifier.background(ShellColors.AccentSurface) else Modifier)
                                .selectable(selected, role = Role.Tab) { page = i }
                                .heightIn(min = 48.dp).padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                                color = if (selected) ShellColors.Accent else ShellColors.TextLo)
                        }
                    }
                }
                key(page) {
                    Column(Modifier.fillMaxWidth().padding(bottom = LocalDockInset.current).verticalScroll(positions[page])
                        .padding(top = 14.dp, bottom = 24.dp)) {
                        when (page) {
                            0 -> FeatureVisibility(edit)
                            1 -> Shortcuts(edit,onKeys,onAgentKeys)
                            else -> ToolDefaults(prefs, edit)
                        }
                    }
                }
            }
        }
    }
    if (reset) ShellyConfirmation("Reset feature settings?",
        "Show all features and shortcuts and restore the original tool defaults. Saved data and other settings stay as they are.",
        { reset = false }) { edit { WorkspaceSettings() } }
    if (error) ShellyAlert(onDismissRequest = { error = false }, title = { Text("Could not save settings") },
        text = { Text("Your previous choices are still in place.") },
        confirmButton = { ShellyTextButton({ error = false }) { Text("OK") } })
}

@Composable
private fun Hint(message: String) {
    Text(message, style = MaterialTheme.typography.bodyMedium, color = ShellColors.TextLo)
}

@Composable
private fun Visibility(
    edit: EditWorkspace, feature: Feature, title: String, detail: String?, icon: ImageVector,
    enabled: Boolean = true,
) {
    SwitchRow(title, detail, LocalWorkspace.current.shows(feature),
        { show -> edit { it.withVisibility(feature, show) } }, icon = icon, enabled = enabled)
}

@Composable
private fun FeatureVisibility(edit: EditWorkspace) {
    val running = Tunnels.jobs.isNotEmpty()
    val locked = "Stop active tunnels before hiding this."
    Hint("Home and Settings always stay visible. Hiding a feature keeps its saved data.")
    Group("Navigation") {
        Visibility(edit, Feature.Sessions, "Sessions tab", "Manage shells, files and transfers", ShellIcons.Terminal)
        SettingDivider()
        Visibility(edit, Feature.Monitor, "Monitor tab", "Server health, processes and logs", ShellIcons.MonitorHeart)
        SettingDivider()
        Visibility(edit, Feature.Library, "Library tab", if (running) locked else "Keys, saved commands and tools",
            ShellIcons.Layers, !running)
    }
    if (LocalWorkspace.current.shows(Feature.Library)) {
        Group("Library tools") {
            Visibility(edit, Feature.Automation, "Automation", "Runbooks and multi-host commands", ShellIcons.PlayCircle)
            SettingDivider()
            Visibility(edit, Feature.Tunnels, "SSH tunnels",
                if (running) locked else "Port forwarding in Access. SSH settings stay available.", ShellIcons.Route, !running)
            SettingDivider()
            Visibility(edit, Feature.RecentConnections, "Recent connections", "Show the activity list in Library", ShellIcons.History)
        }
    }
    if (LocalWorkspace.current.shows(Feature.Sessions)) {
        Group("Session tools") {
            Visibility(edit, Feature.SessionCount, "Session count", "Show the number of open shells on the tab", ShellIcons.Layers)
            SettingDivider()
            Visibility(edit, Feature.Agents, "Agents", "Follow Claude Code, Codex and others in tmux or Herdr. Hiding this also turns off their alerts", ShellIcons.Assistant)
            SettingDivider()
            Visibility(edit, Feature.Tmux, "tmux controls", "Create and manage remote sessions", ShellIcons.Prompt)
        }
    }
}

@Composable
private fun Shortcuts(edit: EditWorkspace,onKeys:()->Unit,onAgentKeys:()->Unit) {
    WorkspaceRow("Customize shortcut keys","Reorder the terminal bar and More keys, or create a shortcut",ShellIcons.Keyboard,onClick=onKeys)
    Spacer(Modifier.height(12.dp))
    if (LocalWorkspace.current.shows(Feature.Agents)) {
        WorkspaceRow("Customize agent keys", "Choose separate keys for the terminal in Agents", ShellIcons.Assistant, onClick = onAgentKeys)
        Spacer(Modifier.height(12.dp))
    }
    Group("Home shortcuts") {
        Visibility(edit, Feature.HomeHosts, "Hosts", null, ShellIcons.Dns)
        SettingDivider()
        Visibility(edit, Feature.HomeFiles, "Files", null, ShellIcons.FolderOpen)
        SettingDivider()
        Visibility(edit, Feature.HomeSnippets, "Snippets", null, ShellIcons.DataObject)
        SettingDivider()
        Visibility(edit, Feature.HomeHistory, "History", "Recording is controlled under Security", ShellIcons.History)
    }
    Group("Terminal toolbar") {
        Visibility(edit, Feature.TerminalNewTab, "New terminal tab", "Show the plus button beside open shells", ShellIcons.Add)
    }
}

@Composable
private fun Option(title: String, value: String, choices: List<String>, icon: ImageVector, choose: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        ChoiceMenu(value, choices, icon, "Choose ${title.lowercase()}", select = choose)
    }
}

@Composable
private fun ToolDefaults(prefs: WorkspaceSettings, edit: EditWorkspace) {
    val library = prefs.shows(Feature.Library)
    val automation = library && prefs.shows(Feature.Automation)
    val tunnels = library && prefs.shows(Feature.Tunnels)
    val monitor = prefs.shows(Feature.Monitor)
    Hint(if (monitor || automation || tunnels) "These defaults apply when you open a tool. Hidden tools keep their settings."
        else "Turn on Monitor, Automation or SSH tunnels in Features to edit their defaults.")
    if (monitor) Group("Monitor defaults") {
        Option("Refresh interval", "${prefs.refreshSeconds}s", WorkspaceSettings.intervals.map { "${it}s" },
            ShellIcons.Schedule) { value -> edit { it.copy(refreshSeconds = value.dropLast(1).toInt()) } }
        SettingDivider()
        SwitchRow("Start paused", "Wait for Refresh or Resume before connecting", prefs.startPaused,
            { on -> edit { it.copy(startPaused = on) } }, icon = ShellIcons.PauseCircle)
        SettingDivider()
        SwitchRow("Read-only Monitor", "Remove process, service and container actions", prefs.readOnlyMonitor,
            { on -> edit { it.copy(readOnlyMonitor = on) } }, icon = ShellIcons.Lock)
        SettingDivider()
        Visibility(edit, Feature.Containers, "Container views", "Show Docker and Podman", ShellIcons.Container)
    }
    if (automation) Group("Automation") {
        Option("Command timeout", "${prefs.timeoutSeconds}s", WorkspaceSettings.timeouts.map { "${it}s" },
            ShellIcons.Schedule) { value -> edit { it.copy(timeoutSeconds = value.dropLast(1).toInt()) } }
        SettingDivider()
        SwitchRow("Parallel runs", "Run on up to three hosts at a time", prefs.parallel,
            { on -> edit { it.copy(parallel = on) } }, icon = ShellIcons.PlayCircle)
        SettingDivider()
        SwitchRow("Stop on error", "Skip pending hosts after a failure", prefs.stopOnError,
            { on -> edit { it.copy(stopOnError = on) } }, icon = ShellIcons.Stop)
    }
    if (tunnels) Group("SSH tunnels") {
        Option("New tunnel type", prefs.tunnelType, WorkspaceSettings.tunnelTypes, ShellIcons.Route) { value ->
            edit { it.copy(tunnelType = value) }
        }
        SettingDivider()
        SwitchRow("Confirm before starting", "Review the host and forwarding details", prefs.confirmTunnel,
            { on -> edit { it.copy(confirmTunnel = on) } }, icon = ShellIcons.GppGood)
    }
}
