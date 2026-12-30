@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.shelly.app.ui.agents

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Host
import com.shelly.app.data.agents.*
import com.shelly.app.data.agents.CodeLine
import com.shelly.app.ui.ai.agent.fileDiff
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Turns chat and approvals on or off for a host. Nothing is written before the exact change is shown. */
@Composable
internal fun AgentSetup(vm: AgentsViewModel, host: Host, first: AgentKind? = null, changed: () -> Unit = {}, dismiss: () -> Unit) {
    val installer = remember(host.id) { vm.installer(host.id) }
    DisposableEffect(host.id) { vm.link(host.id).start(); onDispose { vm.update() } }
    val installed = remember { mutableStateMapOf<AgentKind, Boolean>() }
    val outdated = remember { mutableStateListOf<AgentKind>() }
    var missing by remember { mutableStateOf(emptySet<AgentKind>()) }
    var checking by remember { mutableStateOf(true) }
    /** The agent whose page is open, and whether it is being turned off. */
    var page by remember { mutableStateOf(first?.let { it to !it.chat }) }
    var proposal by remember { mutableStateOf<HookProposal?>(null) }
    var preparing by remember { mutableStateOf<Job?>(null) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var finished by remember { mutableStateOf<Pair<AgentKind, Boolean>?>(null) }
    val scope = rememberCoroutineScope()
    // An earlier Shelly had chat for Hermes. Where it is on, it can still be turned off.
    val kinds = AgentKind.entries.filter { it.chat || it == AgentKind.Hermes && installed[it] == true }
    fun open(kind: AgentKind, remove: Boolean) {
        preparing?.cancel()
        page = kind to remove
        proposal = null
        problem = null
        finished = null
        loading = true
        preparing = scope.launch {
            try { proposal = installer.propose(kind, remove) } catch (failure: CancellationException) { throw failure }
            catch (failure: Exception) { problem = failure.message ?: "That didn’t work." }
            loading = false
        }
    }
    fun close() {
        preparing?.cancel()
        page = null
        proposal = null
        problem = null
    }
    fun save(now: HookProposal) = scope.launch {
        saving = true
        problem = null
        try {
            installer.apply(now)
            installed[now.kind] = !now.remove
            outdated.remove(now.kind)
            if (now.remove && kinds.none { installed[it] == true }) installer.removeScript()
            finished = (now.kind to !now.remove).takeIf { !now.remove || !now.kind.chat }
            page = null
            proposal = null
            changed()
        } catch (failure: CancellationException) { throw failure }
        catch (failure: Exception) { problem = failure.message ?: "That didn’t work." }
        finally { saving = false }
    }
    LaunchedEffect(Unit) {
        first?.let { open(it, !it.chat) }
        // An agent that runs on this host is installed, wherever its command may be.
        val running = vm.current().filter { it.hostId == host.id && it.state != AgentState.Ended }.map { it.kind }.toSet()
        try {
            coroutineScope {
                launch { offer(vm.link(host.id)).agents.let { missing = kinds.toSet() - it - running } }
                for (kind in kinds + AgentKind.Hermes) launch { installed[kind] = installer.installed(kind) { outdated.add(kind) } }
            }
        } catch (failure: CancellationException) { throw failure }
        catch (failure: Exception) { if (page == null) problem = failure.message ?: "Couldn’t check this host." }
        finally { checking = false }
    }
    ShellySheet({ if (!saving) dismiss() }) {
        SheetHeader("Chat and approvals", if (finished != null) "Done" else "Close") { if (!saving) dismiss() }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(PageGutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val now = proposal
            val (kind, remove) = page ?: (null to false)
            problem?.let { StatusBanner(it, true) }
            if (kind == null) {
                finished?.let { (kind, on) ->
                    StatusBanner("Chat is ${if (on) "on" else "off"} for ${kind.label}.", false)
                    Text(when (kind) {
                        AgentKind.Codex -> "Restart Codex on ${host.label}. It will ask you to review new hooks. Choose “Trust all and continue” there, or chat stays off."
                        AgentKind.Pi -> "In a Pi that is already running, send /reload. New ones work right away."
                        AgentKind.Hermes -> "Quit any Hermes that is already running and open it again. Its approvals then appear in the terminal right away."
                        else -> "Restart any ${kind.label} that is already running. New ones work right away."
                    }, style = MaterialTheme.typography.bodyMedium)
                }
                Text("Shelly adds a small script or plugin to ${host.label}. Your agent tells it when it starts, finishes or needs an answer. " +
                    "It opens no ports, needs no account, and sends nothing anywhere else.", color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
                for (agent in outdated) if (installed[agent] == true) {
                    ShellyTextButton({ open(agent, false) }) { Text("Update ${agent.label} for offline approvals") }
                }
                SurfaceCard {
                    kinds.forEachIndexed { index, kind ->
                        if (index > 0) GroupDivider()
                        val on = installed[kind]
                        val absent = kind in missing && on == false
                        ShellyListRow(kind.label, when { on == null -> if (checking) "Checking…" else "Unknown"; absent -> "Not installed on this host"; on -> "On"; else -> "Off" },
                            enabled = !absent, leading = { AgentMark(kind) }) {
                            if (on == null && checking) ShellyProgress(Modifier.padding(end = 16.dp).size(18.dp))
                            else if (on != null && !absent) ShellyTextButton({ open(kind, on) }) { Text(if (on) "Turn off" else "Turn on") }
                        }
                    }
                }
            } else {
                Text(when {
                    remove && (kind.plugin || !kind.chat) -> "Shelly will remove its plugin and its copies of conversations. Everything else stays."
                    remove -> "Shelly will remove its lines from this file. Everything else stays."
                    kind.plugin -> "Shelly will save ~/.shelly/agent.sh and its plugin for ${kind.label}."
                    else -> "Shelly will save ~/.shelly/agent.sh and add these lines to ${kind.label}’s settings. A copy of the current file is kept next to it."
                }, style = MaterialTheme.typography.bodyMedium)
                if (!remove) when (kind) {
                    AgentKind.Codex, AgentKind.Claude -> "Requests stay on this host while your phone is offline. The hook can wait up to seven days while the agent runs. Codex hides its terminal prompt while waiting."
                    AgentKind.Pi -> "Pi runs tools without asking, unless you install an extension that asks. Shelly doesn’t change that. It shows what such an extension asks."
                    AgentKind.OpenCode -> "Needs OpenCode 1.18.29 or later. The plugin keeps a copy of recent messages on the host, readable only by you, for a day after you last use them."
                    else -> null
                }?.let { Text(it, color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium) }
                if (now == null) {
                    if (loading) Busy(if (kind == AgentKind.Hermes) "Checking Hermes’ settings. On a small server this can take a minute." else "Checking ${kind.label}’s settings…")
                    return@Column
                }
                if (saving && now.commands.isNotEmpty()) Busy("Hermes is changing its settings. On a small server this can take a minute.")
                now.settings?.let { (path, lines) ->
                    Text(inOrder(path), color = ShellColors.TextLo, fontFamily = Mono, style = MaterialTheme.typography.bodySmall)
                    if (lines.isNotEmpty()) ShellyDiffBox(lines, path, maxHeight = 200.dp)
                }
                val files = now.files.filter { it.before != it.after }
                if (files.isEmpty() && now.settings == null) Text("No changes needed.", color = ShellColors.TextLo)
                for (file in files) key(file.path) {
                    // One settings file is shown at once. A plugin's files open one by one, except those this app no longer has.
                    val several = now.kind.plugin || !now.kind.chat
                    val folds = now.kind.plugin
                    var open by remember { mutableStateOf(!several) }
                    Row(Modifier.fillMaxWidth().then(if (folds) Modifier.clickable(onClickLabel = if (open) "Hide contents" else "Show contents") { open = !open }.heightIn(min = 48.dp) else Modifier),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(inOrder(file.path), color = ShellColors.TextLo, fontFamily = Mono, style = MaterialTheme.typography.bodySmall)
                            if (several) Text(if (file.after == null) "Will be removed" else if (file.before == null) "New file, ${file.after.trimEnd().lines().size} lines" else "Update",
                                style = MaterialTheme.typography.labelMedium)
                        }
                        if (folds) ShellIcon(if (open) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null, Modifier.size(18.dp), ShellColors.TextLo)
                    }
                    if (open) ShellyDiffBox(remember(file) { fileDiff(file.before.orEmpty(), file.after.orEmpty()).lines.map { CodeLine(it.kind, it.text, null, null) } }, file.path, maxHeight = 320.dp)
                }
            }
        }
        page?.let { (kind, remove) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                ShellySecondaryButton(::close, Modifier.weight(1f), enabled = !saving) { Text("Not now") }
                val now = proposal
                if (now == null && !loading) ShellyButton({ open(kind, remove) }, Modifier.weight(1f)) { Text("Try again") }
                else ShellyButton({ now?.let(::save) }, Modifier.weight(1f), enabled = now != null && !saving) { Text(if (saving) "Saving…" else if (remove) "Turn off" else if (kind in outdated) "Update" else "Turn on") }
            }
        }
    }
}

@Composable
private fun Busy(text: String) = Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    ShellyProgress(Modifier.size(20.dp))
    Text(text, color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
}
