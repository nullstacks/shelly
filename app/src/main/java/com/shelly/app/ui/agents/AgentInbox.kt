package com.shelly.app.ui.agents

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Host
import com.shelly.app.data.agents.*
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.navigation.LazyPage
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.launch

@Composable
internal fun AgentInbox(vm: AgentsViewModel, hosts: List<Host>, segments: @Composable () -> Unit,
    open: (AgentSession) -> Unit, openTerminal: (AgentSession) -> Unit, newAgent: () -> Unit, addHost: () -> Unit) {
    val sessions = vm.sessions
    var search by remember { mutableStateOf("") }
    var finding by remember { mutableStateOf(false) }
    var setup by remember { mutableStateOf<Host?>(null) }
    val remote = hosts.filter { !it.local }
    val shown = sessions.filter { search.isBlank() || listOf(it.title, it.pane.project, it.host, it.kind.label).any { text -> text.contains(search.trim(), true) } }
    val watched = vm.watching.mapNotNull(vm::host)
    DisposableEffect(vm) { vm.showInbox(true); onDispose { vm.showInbox(false) } }
    LazyPage("Sessions", action = if (remote.isEmpty() || watched.isEmpty()) null else ({
        ShellyFilledIconButton(newAgent) { ShellIcon(ShellIcons.Add, "New agent") }
    })) {
        item(key = "segments") { segments() }
        if (remote.isEmpty()) item(key = "hosts") {
            WorkspaceStart(Pose.Sessions, "Coding agents on your hosts", "Add a host to run Claude Code, Codex and others from here.", "Add a host", addHost)
        } else if (watched.isEmpty()) item(key = "start") {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                WorkspaceStart(Pose.Sessions, "Coding agents on your hosts",
                    "Start one here, or follow one that already runs in tmux or Herdr.", "New agent", newAgent)
                ShellyTextButton({ finding = true }) { Text("Find running agents") }
            }
        }
        if (sessions.size > 6) item(key = "search") { ShellySearchBar(search, { search = it }, "Search agents", compact = true) }
        for ((label, states) in listOf("Needs you" to setOf(AgentState.NeedsYou), "Working" to setOf(AgentState.Working),
            "Done" to setOf(AgentState.Done), "Open" to setOf(AgentState.Ready, AgentState.Open), "Ended" to setOf(AgentState.Ended))) {
            val group = shown.filter { it.state in states }.sortedByDescending { it.at }
            if (group.isEmpty()) continue
            item(key = "label-$label") { SectionLabel(label, topPadding = 4.dp, bottomPadding = 0.dp) }
            items(group.size, key = { "agent-" + group[it].id }) { index ->
                val session = group[index]
                Box(Modifier.animateItem()) { AgentCard(vm, session, { open(session) }, { openTerminal(session) }) }
            }
        }
        if (shown.isEmpty() && sessions.isNotEmpty()) item(key = "none") { WorkspaceEmpty(ShellIcons.SearchOff, "No matches", "Try a project, host or agent name.") }
        else if (watched.isNotEmpty() && sessions.isEmpty()) item(key = "quiet") {
            WorkspaceEmpty(Pose.Sessions, "No agents running", "Agents started in tmux or Herdr on these hosts appear here by themselves.")
        }
        if (watched.isNotEmpty()) item(key = "watched") {
            ShellySection(title = "Hosts") {
                watched.forEachIndexed { index, host ->
                    if (index > 0) GroupDivider()
                    WatchedHost(vm, host) { setup = host }
                }
                HorizontalDivider(color = CardBorder)
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) { ShellyTextButton({ finding = true }) { Text("Look on another host") } }
            }
        }
        if (watched.isNotEmpty()) item(key = "alerts") {
            SurfaceCard {
                SwitchRow("Agent alerts", "Tells you when an agent needs you or finishes. Works while Shelly stays connected in the background. " +
                    "If Android closes Shelly, alerts stop until you open it.", vm.alerts, vm::chooseAlerts)
            }
        }
    }
    if (finding) ShellyHostPicker(remote.filter { it.id !in vm.watching }, null, { finding = false }, "Find agents on") { finding = false; vm.watch(it.id) }
    setup?.let { AgentSetup(vm, it) { setup = null } }
}

@Composable
private fun WatchedHost(vm: AgentsViewModel, host: Host, setup: () -> Unit) {
    val link = vm.link(host.id)
    val state by link.state.collectAsState()
    val snapshot by link.snapshot.collectAsState()
    var menu by remember { mutableStateOf(false) }
    val detail = when (val now = state) {
        LinkState.Online -> when {
            snapshot?.tmuxMissing == true -> if (snapshot?.herdrOld == true) "Herdr is too old" else "tmux isn’t installed"
            snapshot?.herdrOld == true -> "Connected. Update Herdr to use it here"
            else -> "Connected"
        }
        LinkState.Connecting, LinkState.Idle -> "Connecting…"
        is LinkState.Offline -> now.message
    }
    Column {
        ShellyListRow(host.label, detail, leading = { OsAvatar(host.displayOs, RowIcon) }) {
            if (state is LinkState.Offline) ShellyIconButton(link::retry) { ShellIcon(ShellIcons.Refresh, "Reconnect to ${host.label}") }
            Box {
                ShellyIconButton({ menu = true }) { ShellIcon(ShellIcons.MoreVert, "Options for ${host.label}") }
                ShellyMenu(menu, { menu = false }) {
                    ShellyMenuItem({ Text("Chat and approvals") }, { menu = false; setup() }, leadingIcon = { ShellIcon(ShellIcons.Tune, null) })
                    ShellyMenuItem({ Text("Stop looking here") }, { menu = false; vm.unwatch(host.id) }, leadingIcon = { ShellIcon(ShellIcons.VisibilityOff, null) })
                }
            }
        }
        if (snapshot?.tmuxMissing == true) TmuxMissing(snapshot?.herdrOld == true, Modifier.padding(horizontal = CardInset).padding(bottom = 12.dp))
    }
}

@Composable
internal fun TmuxMissing(herdrOld: Boolean, modifier: Modifier = Modifier) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val banner = LocalBanner.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Agents run in tmux or Herdr, so they keep working after you disconnect. ${if (herdrOld) "Update Herdr, or install tmux" else "Install tmux"} with your package manager, for example:",
            color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
        for (command in listOf("sudo apt install tmux", "brew install tmux")) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(command, Modifier.weight(1f), fontFamily = Mono, style = MaterialTheme.typography.bodyMedium.leftToRight())
            ShellyIconButton({ clipboard.setText(androidx.compose.ui.text.AnnotatedString(command)); banner("Command copied") }) {
                ShellIcon(ShellIcons.ContentCopy, "Copy $command", Modifier.size(19.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AgentCard(vm: AgentsViewModel, session: AgentSession, open: () -> Unit, openTerminal: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        SurfaceCard(Modifier.alpha(if (session.online) 1f else .6f)) {
            Row(Modifier.fillMaxWidth().clip(CardShape).combinedClickable(onLongClickLabel = "Agent options", onLongClick = { menu = true }, onClick = open)
                .padding(CardInset), horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                AgentMark(session.kind, CardIcon)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(session.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Normal)
                        Text(ago(session.at), color = ShellColors.TextLo, style = MaterialTheme.typography.labelMedium)
                    }
                    if (session.activity.isNotBlank() && session.activity != session.title) Text(session.activity, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (session.state == AgentState.NeedsYou) ShellColors.TextHi else ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(listOfNotNull(session.pane.project.takeIf { it != session.title }, session.host, session.pane.runtime.name.takeIf { session.pane.runtime == HerdrRuntime }).joinToString(" · "), Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                        StateMark(session.state)
                    }
                }
            }
        }
        SessionMenu(vm, session, menu, { menu = false }, openTerminal)
    }
}

/** Shared by the inbox and the workspace. */
@Composable
internal fun SessionMenu(vm: AgentsViewModel, session: AgentSession, open: Boolean, close: () -> Unit, openTerminal: (() -> Unit)?,
    ended: () -> Unit = {}, more: @Composable ColumnScope.(() -> Unit) -> Unit = {}) {
    var renaming by remember { mutableStateOf(false) }
    var ending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val banner = LocalBanner.current
    fun act(work: suspend () -> String?, done: () -> Unit = {}) {
        scope.launch {
            val problem = try { work() } catch (failure: Exception) { failure.message ?: "That didn’t work." }
            if (problem != null) banner(problem) else done()
        }
    }
    ShellyMenu(open, close) {
        more(close)
        if (openTerminal != null) ShellyMenuItem({ Text("Open terminal") }, { close(); openTerminal() }, leadingIcon = { ShellIcon(ShellIcons.Prompt, null) })
        ShellyMenuItem({ Text("Rename session") }, { close(); renaming = true }, leadingIcon = { ShellIcon(ShellIcons.DriveFileRenameOutline, null) }, enabled = session.online)
        ShellyMenuItem({ Text("End session", color = ShellColors.Danger) }, { close(); ending = true },
            leadingIcon = { ShellIcon(ShellIcons.Power, null, tint = ShellColors.Danger) }, enabled = session.online)
    }
    val tmux = session.pane.runtime == TmuxRuntime
    if (renaming) {
        var name by remember { mutableStateOf(if (tmux) session.pane.session else session.title) }
        ShellyAlert({ renaming = false }, title = { Text("Rename session") },
            text = { ShellyField(name, { name = it.take(64) }, label = { Text("Session name") }, singleLine = true,
                supportingText = if (tmux) ({ Text("Letters, numbers, - and _") }) else null) },
            confirmButton = { ShellyTextButton({ renaming = false; act({ vm.rename(session, name) }) }, enabled = nameFits(session.pane, name)) { Text("Rename") } },
            dismissButton = { ShellyTextButton({ renaming = false }) { Text("Cancel") } }, presentation = Presentation.Form)
    }
    if (ending) ShellyConfirmation("End ${if (tmux) session.pane.session else session.kind.label + " in " + session.pane.project}?",
        "This closes ${session.pane.runtime.closes} on ${session.host}, and stops ${session.kind.label} and anything else running in it.",
        { ending = false }, "End session", Presentation.Destructive) { act({ vm.end(session) }, ended) }
}
