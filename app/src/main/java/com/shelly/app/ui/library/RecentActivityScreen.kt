package com.shelly.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Host
import com.shelly.app.data.ShellRepository
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class RecentFilter { All, Connected, Pinned }
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun RecentActivityScreen(
    hosts: List<Host>, repo: ShellRepository, onConnect: (String) -> Unit,
    onFiles: (String) -> Unit, onHistory: (String) -> Unit, onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(RecentFilter.All) }
    var clearing by remember { mutableStateOf<List<Host>>(emptyList()) }
    var menu by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val recent = remember(hosts) {
        hosts.filter { it.lastConnectedAt > 0 || it.lastConnected != null }.sortedByDescending(Host::lastConnectedAt)
    }
    val matches = remember(recent, query, filter) {
        val term = query.trim()
        recent.filter { host ->
            val include = when (filter) {
                RecentFilter.All -> true
                RecentFilter.Connected -> host.online
                RecentFilter.Pinned -> host.favorite
            }
            include && (host.matchesHost(term) || host.group.contains(term, true) ||
                host.tags.any { it.contains(term, true) })
        }
    }
    fun update(action: () -> Unit) {
        runCatching(action).onFailure { error = "Couldn’t save your changes. Try again." }
    }
    ScreenScaffold("Recent activity", compact = true, navigationIcon = { WorkspaceBack(onBack) },
        actions = {
            if (recent.isNotEmpty()) Box {
                ShellyIconButton({ menu = true }) { ShellIcon(ShellIcons.MoreHoriz, "Activity options") }
                ShellyMenu(menu, { menu = false }) {
                    ShellyMenuItem({ Text("Clear all recents", color = ShellColors.Danger) },
                        { menu = false; clearing = recent })
                }
            }
        }) {
        if (recent.isEmpty()) {
            WorkspaceEmpty(Pose.Recent, "No connections yet",
                "Your saved hosts will appear here after you connect.", Modifier.align(Alignment.Center))
        } else {
            Column(Modifier.fillMaxSize().imePadding().padding(horizontal = PageGutter).padding(top = DetailTopInset)) {
                ShellySearchBar(query, { query = it }, "Search hosts, groups or tags", Modifier.fillMaxWidth(), compact = true)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecentFilter.entries.forEach { option ->
                        ShellyFilter(filter == option, { filter = option }, { Text(option.name) })
                    }
                }
                if (matches.isEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No matching connections", style = MaterialTheme.typography.titleMedium)
                        ShellyTextButton({ query = ""; filter = RecentFilter.All }) { Text("Reset filters") }
                    }
                } else key(query, filter) {
                    val groups = matches.groupBy { if (it.lastConnectedAt > 0) historyDay(it.lastConnectedAt) else "Earlier" }
                    LazyColumn(contentPadding = PaddingValues(bottom = LocalDockInset.current + 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        groups.forEach { (day, entries) ->
                            item { SectionLabel(day, topPadding = 4.dp, bottomPadding = 0.dp) }
                            items(entries, key = Host::id) { host ->
                                RecentConnection(host, Modifier.animateItem(), { onConnect(host.id) }, { onFiles(host.id) },
                                    { onHistory(host.id) }, { update { repo.setFavorite(host.id, !host.favorite) } },
                                    { clearing = listOf(host) })
                            }
                        }
                    }
                }
            }
        }
    }
    if (clearing.isNotEmpty()) {
        val targets = clearing
        val title = targets.singleOrNull()?.let { "Remove ${it.label} from recents?" } ?: "Clear all recent connections?"
        ShellyConfirmation(title, "Saved hosts, open sessions and command history will stay unchanged.",
            { clearing = emptyList() }, label = if (targets.size == 1) "Remove" else "Clear all") {
            update { repo.clearRecentConnections(targets.mapTo(mutableSetOf()) { it.id }) }
            if (targets.size == recent.size) { query = ""; filter = RecentFilter.All }
        }
    }
    error?.let { message ->
        ShellyAlert(onDismissRequest = { error = null }, text = { Text(message) },
            confirmButton = { ShellyTextButton({ error = null }) { Text("OK") } })
    }
}

@Composable
private fun RecentConnection(
    host: Host, modifier: Modifier, connect: () -> Unit, files: () -> Unit, history: () -> Unit, pin: () -> Unit, remove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val time = if (host.lastConnectedAt > 0) Instant.ofEpochMilli(host.lastConnectedAt)
        .atZone(ZoneId.systemDefault()).format(timeFormat) else host.lastConnected.orEmpty()
    SurfaceCard(modifier) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Reconnect", onClick = connect)
            .padding(start = CardInset, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            OsAvatar(host.displayOs, CardIcon, host.online)
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(host.label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (host.favorite) ShellIcon(ShellIcons.PushPin, "Pinned host",
                        Modifier.padding(start = 6.dp).size(15.dp), tint = ShellColors.Accent)
                }
                Text(host.endpoint, style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo,
                    maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                Text(if (host.online) "Connected · $time" else time,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (host.online) ShellColors.Online else ShellColors.TextLo)
            }
            ShellyIconButton(files) { ShellIcon(ShellIcons.FolderOpen, "Files on ${host.label}", Modifier.size(22.dp)) }
            Box {
                ShellyIconButton({ menu = true }) {
                    ShellIcon(ShellIcons.MoreHoriz, "Options for ${host.label}", tint = ShellColors.TextLo)
                }
                ShellyMenu(menu, { menu = false }) {
                    ShellyMenuItem({ Text("Reconnect") }, { menu = false; connect() },
                        leadingIcon = { ShellIcon(ShellIcons.Terminal, null) })
                    ShellyMenuItem({ Text("Command history") }, { menu = false; history() },
                        leadingIcon = { ShellIcon(ShellIcons.History, null) })
                    ShellyMenuItem({ Text(if (host.favorite) "Unpin" else "Pin to Home") }, { menu = false; pin() },
                        leadingIcon = { ShellIcon(if (host.favorite) ShellIcons.Unpin else ShellIcons.PushPin, null) })
                    ShellyMenuItem({ Text("Remove from recents", color = ShellColors.Danger) },
                        { menu = false; remove() }, leadingIcon = {
                            ShellIcon(ShellIcons.DeleteOutline, null, tint = ShellColors.Danger)
                        })
                }
            }
        }
    }
}
