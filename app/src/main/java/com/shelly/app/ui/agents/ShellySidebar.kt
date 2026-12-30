package com.shelly.app.ui.agents

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.shelly.app.data.agents.AgentState
import com.shelly.app.data.agents.ProjectBrief
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.terminal.TerminalViewModel
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.delay

internal data class SidebarShell(val id: String, val hostId: String, val folder: String, val label: String)

/** One project on one host. [folder] is empty for shells that belong to no project. */
internal data class SidebarGroup(val hostId: String, val folder: String, val name: String, val agents: List<AgentSession>, val shells: List<SidebarShell>) {
    val key get() = "$hostId:$folder"
}

private fun rank(state: AgentState) = when (state) { AgentState.NeedsYou -> 0; AgentState.Working -> 1; AgentState.Done -> 2; AgentState.Ended -> 4; else -> 3 }

/** Projects keep the order of [sessions], so rows don't jump between them. A shell joins the innermost project that holds its folder. */
internal fun sidebarGroups(sessions: List<AgentSession>, shells: List<SidebarShell>, pinned: (AgentSession) -> Boolean, hostName: (String) -> String): List<SidebarGroup> {
    val projects = sessions.groupBy { it.hostId to it.pane.folder }
    val homes = shells.groupBy { shell ->
        projects.keys.filter { (host, folder) -> host == shell.hostId && folder.isNotEmpty() && (shell.folder == folder || shell.folder.startsWith(folder.trimEnd('/') + "/")) }
            .maxByOrNull { it.second.length } ?: (shell.hostId to "")
    }
    return (projects.keys + homes.keys).map { place ->
        val agents = projects[place].orEmpty().sortedWith(compareBy<AgentSession>({ !pinned(it) }, { rank(it.state) }).thenByDescending { it.at })
        SidebarGroup(place.first, place.second, agents.firstOrNull()?.pane?.project ?: hostName(place.first), agents, homes[place].orEmpty())
    }
}

/** Every project, agent and shell. [visible] is false while the drawer that holds it is closed. */
@Composable
internal fun ShellySidebar(vm: AgentsViewModel, sessions: List<AgentSession>, current: String, terminal: TerminalViewModel, fixed: Boolean, visible: Boolean,
    open: (AgentSession) -> Unit, newAgent: () -> Unit, openShell: (String) -> Unit) {
    val tabs by terminal.tabs.collectAsStateWithLifecycle()
    val shells = tabs.filter { tab -> tab.mux == null || sessions.none { it.hostId == tab.hostId && it.pane.mux == tab.mux } }
        .map { SidebarShell(it.id, it.hostId, it.cwd, it.title.trim().ifEmpty { "Shell" }) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(visible, lifecycle, sessions.filter { it.online }.map { it.hostId to it.pane.folder }.toSet()) {
        if (visible) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { vm.refreshBriefs(); delay(30_000) } }
    }
    SidebarList(vm, sessions, shells, current, open, openShell, newAgent, if (fixed) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
}

@Composable
internal fun SidebarList(vm: AgentsViewModel, sessions: List<AgentSession>, shells: List<SidebarShell>, current: String,
    open: (AgentSession) -> Unit, openShell: (String) -> Unit, newAgent: () -> Unit, modifier: Modifier = Modifier) {
    var search by remember { mutableStateOf("") }
    val wanted = search.trim()
    fun found(vararg texts: String) = wanted.isEmpty() || texts.any { it.contains(wanted, true) }
    fun hostName(id: String) = vm.host(id)?.label ?: sessions.firstOrNull { it.hostId == id }?.host ?: "Shells"
    val groups = sidebarGroups(sessions, shells, vm::pinned, ::hostName).mapNotNull { group ->
        group.copy(agents = group.agents.filter { found(it.title, group.name, it.host) }, shells = group.shells.filter { found(it.label, group.name, hostName(it.hostId)) })
            .takeIf { it.agents.isNotEmpty() || it.shells.isNotEmpty() }
    }
    val hosts = groups.map { it.hostId }.distinct()
    // Worth the room only where it tells sessions apart.
    val mixed = remember(sessions) { sessions.groupBy { it.hostId }.filterValues { all -> all.distinctBy { it.pane.runtime.name }.size > 1 }.keys }
    Column(Modifier.fillMaxSize().background(ShellColors.Surface).then(modifier)) {
        ShellySearchBar(search, { search = it }, "Search sessions", Modifier.padding(12.dp), compact = true)
        LazyColumn(Modifier.weight(1f)) {
            for (host in hosts) {
                // With one host its name says nothing new.
                item(key = "h-$host") {
                    Text(if (hosts.size == 1) "Workspaces" else hostName(host), Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 4.dp).semantics { heading() },
                        color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                }
                for (group in groups.filter { it.hostId == host }) {
                    val closed = group.key in vm.folded && wanted.isEmpty()
                    item(key = "g-${group.key}") { ProjectRow(group, vm.brief(host, group.folder), closed) { if (!vm.folded.remove(group.key)) vm.folded += group.key } }
                    if (closed) continue
                    items(group.agents, key = { it.id }) { SidebarAgent(vm, it, it.id == current, host in mixed) { open(it) } }
                    items(group.shells, key = { "s-" + it.id }) { shell ->
                        Row(Modifier.fillMaxWidth().clickable { openShell(shell.id) }.heightIn(min = 48.dp).padding(start = 42.dp, end = 18.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box {
                                ShellIcon(ShellIcons.Prompt, null, Modifier.size(20.dp), ShellColors.TextLo)
                                Box(Modifier.align(Alignment.TopEnd).offset(2.dp, (-2).dp).size(7.dp).background(ShellColors.Online, CircleShape))
                            }
                            Text(shell.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (groups.isEmpty()) item { Text(if (wanted.isEmpty()) "No sessions yet" else "No matches", Modifier.padding(18.dp), color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium) }
        }
        ShellySecondaryButton(newAgent, Modifier.fillMaxWidth().padding(12.dp)) {
            ShellIcon(ShellIcons.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("New agent")
        }
    }
}

@Composable
private fun ProjectRow(group: SidebarGroup, brief: ProjectBrief?, closed: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (closed) "Show sessions" else "Hide sessions", onClick = toggle).heightIn(min = 48.dp).padding(horizontal = 14.dp)
        .semantics(mergeDescendants = true) { stateDescription = if (closed) "Closed" else "Open" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShellIcon(if (closed) ShellIcons.KeyboardArrowRight else ShellIcons.ExpandMore, null, Modifier.size(18.dp), ShellColors.TextLo)
        Text(group.name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (brief != null) {
            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                ShellIcon(ShellIcons.GitBranch, null, Modifier.size(14.dp), ShellColors.TextLo)
                Text(brief.branch, Modifier.semantics { contentDescription = "Branch ${brief.branch}" }, color = ShellColors.TextLo, fontFamily = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            AheadBehind(brief.ahead, brief.behind)
            if (brief.dirty) Text("*", Modifier.semantics { contentDescription = "Uncommitted changes" }, color = ShellColors.Amber, fontFamily = Mono, style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** Commits that only this side has, and that only the other side has. */
@Composable
internal fun AheadBehind(ahead: Int, behind: Int) {
    if (ahead > 0) Text("↑$ahead", Modifier.semantics { contentDescription = "$ahead to push" }, color = ShellColors.Online, fontFamily = Mono, maxLines = 1, style = MaterialTheme.typography.bodySmall)
    if (behind > 0) Text("↓$behind", Modifier.semantics { contentDescription = "$behind to pull" }, color = ShellColors.Danger, fontFamily = Mono, maxLines = 1, style = MaterialTheme.typography.bodySmall)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SidebarAgent(vm: AgentsViewModel, session: AgentSession, current: Boolean, showRuntime: Boolean, open: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().background(if (current) ShellColors.AccentSurface else Color.Transparent)
            .combinedClickable(onLongClickLabel = "Agent options", onLongClick = { menu = true }, onClick = open)
            .semantics { selected = current }.heightIn(min = 48.dp).padding(start = 16.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(14.dp), contentAlignment = Alignment.Center) { StateMark(session.state) }
            AgentLogo(session.kind, 20.dp)
            Text(session.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            if (vm.pinned(session)) ShellIcon(ShellIcons.PushPin, "Pinned", Modifier.size(14.dp), ShellColors.TextLo)
            if (showRuntime) Text(session.pane.runtime.name, color = ShellColors.TextLo, style = MaterialTheme.typography.labelMedium)
            Text(ago(session.at), color = ShellColors.TextLo, fontFamily = Mono, style = MaterialTheme.typography.labelMedium)
        }
        SessionMenu(vm, session, menu, { menu = false }, null)
    }
}
