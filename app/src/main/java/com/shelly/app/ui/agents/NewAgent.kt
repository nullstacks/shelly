@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.shelly.app.ui.agents

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Host
import com.shelly.app.data.agents.*
import com.shelly.app.data.quote
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What a host offers: its home folder and the agents it has. [herdrOld] is a Herdr that Shelly can't use until it is updated. */
internal class HostOffer(val home: String, val agents: Set<AgentKind>, val tmux: Boolean, val herdr: Boolean = false, val herdrOld: Boolean = false) {
    val runtimes: List<AgentRuntime> get() = listOfNotNull(TmuxRuntime.takeIf { tmux }, HerdrRuntime.takeIf { herdr })
}

internal suspend fun offer(link: AgentLink, kinds: List<AgentKind> = AgentKind.entries): HostOffer {
    val programs = listOf("tmux") + kinds.map { it.program }
    val lines = link.run("printf '\\n%s\\n' \"\$HOME\"; i=0; for c in ${programs.joinToString(" ") { if (it.startsWith("~/")) "\"\$HOME\"/" + quote(it.drop(2)) else quote(it) }}; do " +
        "command -v \"\$c\" >/dev/null 2>&1 && echo \"has \$i\"; i=\$((i+1)); done; " +
        "command -v herdr >/dev/null 2>&1 && { herdr session list --json 2>/dev/null | grep -q '\"sessions\":' && echo 'herdr new' || echo 'herdr old'; }; true", 25).output.lines()
    val found = lines.filter { it.startsWith("has ") }.mapNotNull { it.removePrefix("has ").trim().toIntOrNull() }.toSet()
    return HostOffer(lines.firstOrNull { it.startsWith("/") }?.trim() ?: "/", kinds.filterIndexed { index, _ -> index + 1 in found }.toSet(), 0 in found, "herdr new" in lines, "herdr old" in lines)
}

/** [shellyAgent] opens Shelly's own assistant for a host and folder. Null when it is off. */
@Composable
internal fun NewAgent(vm: AgentsViewModel, hosts: List<Host>, initialHost: String?, dismiss: () -> Unit,
    shellyAgent: ((String, String) -> Unit)?, started: (String, String) -> Unit) {
    val usable = hosts.filter { !it.local }
    var hostId by rememberSaveable { mutableStateOf(initialHost ?: vm.watching.firstOrNull() ?: usable.singleOrNull()?.id) }
    val host = usable.firstOrNull { it.id == hostId }
    var folder by rememberSaveable(hostId) { mutableStateOf(hostId?.let { vm.recentFolders(it).firstOrNull() }.orEmpty()) }
    var kindId by rememberSaveable { mutableStateOf<String?>(null) }
    val kind = vm.kinds.firstOrNull { it.id == kindId }
    /** The form for someone's own agent: a new one, or the one to change. */
    var editing by remember { mutableStateOf<AgentKind?>(null) }
    var offer by remember(hostId) { mutableStateOf<HostOffer?>(null) }
    var problem by remember(hostId) { mutableStateOf<String?>(null) }
    var runtime by remember(hostId) { mutableStateOf(hostId?.let(vm::runtime) ?: TmuxRuntime) }
    var attempt by remember { mutableIntStateOf(0) }
    var starting by remember { mutableStateOf(false) }
    var browsing by remember { mutableStateOf(false) }
    var choosingHost by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    DisposableEffect(hostId) { vm.openWorkspace(hostId); onDispose { } }
    LaunchedEffect(hostId, attempt, vm.own) {
        val id = hostId ?: return@LaunchedEffect
        problem = null
        try {
            val found = offer(vm.link(id), vm.kinds)
            offer = found
            if (folder.isEmpty()) folder = found.home
            if (kind == null || kind !in found.agents && !kind.custom) kindId = found.agents.firstOrNull()?.id
        } catch (failure: CancellationException) { throw failure }
        catch (_: Exception) {
            problem = (vm.link(id).state.value as? LinkState.Offline)?.message ?: "Couldn’t connect to this host."
        }
    }
    // Comparing a fingerprint can take longer than the first try waits. Go on as soon as the host is there.
    LaunchedEffect(hostId, problem) {
        val state = vm.link(hostId ?: return@LaunchedEffect).state
        if (problem == null || state.value is LinkState.Online) return@LaunchedEffect
        state.first { it is LinkState.Online }
        attempt++
    }
    ShellySheet({ if (!starting) dismiss() }) {
        SheetHeader("New agent", "Cancel") { if (!starting) dismiss() }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = PageGutter).padding(bottom = 12.dp)) {
            SectionLabel("Where", topPadding = 8.dp)
            SurfaceCard {
                Row(Modifier.clickable(enabled = !starting, onClickLabel = "Change host") { choosingHost = true }, verticalAlignment = Alignment.CenterVertically) {
                    if (host == null) ShellyListRow("Choose a host", null, leading = { IconTile(ShellIcons.Dns, ShellColors.Sky, RowIcon) },
                        trailing = { ShellIcon(ShellIcons.ExpandMore, null, tint = ShellColors.TextLo) })
                    else ShellyHostRow(host) { ShellIcon(ShellIcons.ExpandMore, null, tint = ShellColors.TextLo) }
                }
                if (host != null) {
                    GroupDivider()
                    ShellyListRow(folder.trimEnd('/').substringAfterLast('/').ifEmpty { folder.ifEmpty { "Folder" } }, folder.ifEmpty { "Connecting…" },
                        Modifier.clickable(enabled = offer != null && !starting, onClickLabel = "Browse folders") { browsing = true }, monospaceDetail = true,
                        leading = { IconTile(ShellIcons.Folder, ShellColors.Amber, RowIcon) }) {
                        ShellIcon(ShellIcons.KeyboardArrowRight, null, Modifier.size(20.dp), ShellColors.TextLo)
                    }
                }
            }
            val recent = hostId?.let(vm::recentFolders).orEmpty().filter { it != folder }.take(3)
            for (path in recent) ShellyListRow(path.trimEnd('/').substringAfterLast('/'), path,
                Modifier.clickable(enabled = !starting) { folder = path }, monospaceDetail = true,
                leading = { ShellIcon(ShellIcons.History, null, Modifier.padding(horizontal = 8.dp).size(20.dp), ShellColors.TextLo) })
            val now = offer
            when {
                host == null -> Unit
                problem != null -> {
                    StatusBanner(problem.orEmpty(), true, Modifier.padding(top = 12.dp))
                    ShellyTextButton({ vm.link(host.id).retry(); attempt++ }) { Text("Try again") }
                }
                now == null -> Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                    ShellyProgress(Modifier.size(20.dp)); Text("Looking for agents…", color = ShellColors.TextLo)
                }
                now.runtimes.isEmpty() -> TmuxMissing(now.herdrOld, Modifier.padding(top = 16.dp))
                else -> {
                    if (now.runtimes.size > 1) {
                        SectionLabel("Run in")
                        ShellySegments(now.runtimes.map { it.name }, now.runtimes.indexOf(runtime), !starting) { runtime = now.runtimes[it]; vm.chooseRuntime(host.id, runtime) }
                    }
                    SectionLabel("Agent")
                    SurfaceCard(Modifier.selectableGroup()) {
                        val shown = AgentKind.entries.filter { it in now.agents } + AgentKind.entries.filter { it.chat && it !in now.agents } + vm.own
                        shown.forEachIndexed { index, option ->
                            if (index > 0) GroupDivider()
                            // The host is asked without the shell's own aliases, so one of these may start even if it wasn't found.
                            val has = option in now.agents || option.custom
                            ShellyListRow(option.label, when { option.custom -> if (option in now.agents) option.command else "Not found on this host. You can still try it"
                                !has -> "Not installed on this host"; option.chat -> null; else -> "Terminal view only" },
                                Modifier.selectable(kind == option, enabled = has && !starting, role = Role.RadioButton) { kindId = option.id },
                                enabled = has, leading = { AgentMark(option) }) {
                                if (kind == option) ShellIcon(ShellIcons.Check, null, Modifier.size(22.dp), ShellColors.Accent)
                                if (option.custom) ShellyIconButton({ editing = option }, enabled = !starting) { ShellIcon(ShellIcons.Edit, "Change ${option.label}", Modifier.size(20.dp)) }
                            }
                        }
                        GroupDivider()
                        ShellyListRow("Add another agent", "Any command that runs in a terminal", Modifier.clickable(enabled = !starting) { editing = AgentKind.own("", "", "") },
                            leading = { IconTile(ShellIcons.Add, ShellColors.Accent, RowIcon) })
                        if (shellyAgent != null) {
                            GroupDivider()
                            ShellyListRow("Shelly’s own agent", "Uses your AI provider. Nothing to install", Modifier.clickable(enabled = !starting) { shellyAgent(host.id, folder) },
                                leading = { IconTile(ShellIcons.Assistant, ShellColors.Accent, RowIcon) }) {
                                ShellIcon(ShellIcons.KeyboardArrowRight, null, Modifier.size(20.dp), ShellColors.TextLo)
                            }
                        }
                    }
                    Text("Shelly also knows Gemini, Cursor, Copilot, Qwen, Kimi, Crush and more. They appear here once they are installed on the host.",
                        Modifier.padding(horizontal = CardInset, vertical = 10.dp), color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        val chosen = kind
        ShellyButton({
            starting = true
            scope.launch {
                try {
                    val session = vm.launch(host!!.id, folder, chosen!!, runtime.takeIf { it in offer!!.runtimes } ?: offer!!.runtimes.first())
                    val key = withTimeoutOrNull(12_000) {
                        vm.link(host.id).snapshot.first { all -> all?.panes?.any { it.mux == session } == true }!!.panes.first { it.mux == session }.key
                    } ?: error("The session started but didn’t show up. Check the Agents list.")
                    vm.desk(host.id, key).started(chosen)
                    started(host.id, key)
                } catch (failure: CancellationException) { throw failure }
                catch (failure: Exception) { problem = failure.message ?: "Couldn’t start the agent." }
                finally { starting = false }
            }
        }, Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 16.dp), enabled = !starting && chosen != null && offer?.runtimes?.isNotEmpty() == true && folder.startsWith("/")) {
            if (starting) { ShellyProgress(Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
            Text(if (starting) "Starting…" else "Start " + (chosen?.label ?: "agent"), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    editing?.let { old ->
        OwnAgent(old, { editing = null }, { vm.keep(it); kindId = it.id; editing = null }) { vm.forget(old); if (kindId == old.id) kindId = null; editing = null }
    }
    if (choosingHost) ShellyHostPicker(usable, hostId, { choosingHost = false }) { choosingHost = false; hostId = it.id }
    val link = hostId?.let(vm::link)
    if (browsing && link != null) FolderPicker(link, folder, { browsing = false }) { browsing = false; folder = it }
}

/** A name and a command. They stay on this phone and work on every host. */
@Composable
private fun OwnAgent(old: AgentKind, dismiss: () -> Unit, save: (AgentKind) -> Unit, remove: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(old.label) }
    var command by rememberSaveable { mutableStateOf(old.command) }
    val fresh = old.id.isEmpty()
    ShellyAlert(dismiss, title = { Text(if (fresh) "Add an agent" else "Change this agent") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ShellyField(name, { name = it.filterNot(Char::isISOControl).take(40) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
            ShellyField(command, { command = it.filterNot(Char::isISOControl).take(500) }, Modifier.fillMaxWidth(), label = { Text("Command") }, singleLine = true,
                supportingText = { Text("As you would type it, for example my-agent --fast") }, textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.None, autoCorrectEnabled = false))
            if (!fresh) ShellyTextButton(remove) { Text("Remove from Shelly", color = ShellColors.Danger) }
        }
    }, confirmButton = {
        ShellyTextButton({ save(AgentKind.own(old.id.ifEmpty { "own-" + java.util.UUID.randomUUID().toString().take(8) }, name, command)) },
            enabled = AgentKind.problem(name, command) == null) { Text("Save") }
    }, dismissButton = { ShellyTextButton(dismiss) { Text("Cancel") } }, presentation = Presentation.Form)
}

@Composable
private fun FolderPicker(link: AgentLink, start: String, dismiss: () -> Unit, choose: (String) -> Unit) {
    var path by remember { mutableStateOf(start) }
    var typed by remember { mutableStateOf(start) }
    var folders by remember { mutableStateOf<List<String>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(path) {
        folders = null
        problem = null
        try {
            val result = link.run("cd -- ${quote(path)} 2>/dev/null || exit 90; ls -1Ap 2>/dev/null | grep '/\$' | head -n 1000; true", 20)
            if (result.exit == 90) problem = "This folder doesn’t exist or can’t be opened."
            // Hidden folders last: projects are rarely there.
            folders = result.output.lines().filter { it.endsWith("/") }.map { it.dropLast(1) }.sortedWith(compareBy({ it.startsWith(".") }, { it.lowercase() }))
        } catch (failure: CancellationException) { throw failure } catch (_: Exception) { problem = "Couldn’t read this folder." }
    }
    fun go(next: String) { path = next; typed = next }
    ShellySheet(dismiss) {
        SheetHeader("Choose a folder", "Cancel", dismiss)
        Row(Modifier.padding(horizontal = PageGutter, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            ShellyIconButton({ go(path.trimEnd('/').substringBeforeLast('/').ifEmpty { "/" }) }, enabled = path != "/") { ShellIcon(ShellIcons.ArrowUpward, "Parent folder") }
            ShellyField(typed, { typed = it }, Modifier.weight(1f), singleLine = true, textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Go,
                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.None, autoCorrectEnabled = false),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { if (typed.startsWith("/")) go(typed) }))
        }
        HorizontalDivider(color = CardBorder)
        androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f, fill = false).heightIn(min = 240.dp)) {
            val list = folders
            if (problem != null) item { StatusBanner(problem.orEmpty(), true, Modifier.padding(PageGutter)) }
            else if (list == null) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { ShellyProgress(Modifier.size(24.dp)) } }
            else if (list.isEmpty()) item { Text("No folders in here.", Modifier.padding(24.dp), color = ShellColors.TextLo) }
            items(list.orEmpty().size) { index ->
                val name = list.orEmpty()[index]
                Row(Modifier.fillMaxWidth().clickable { go(path.trimEnd('/') + "/" + name) }.heightIn(min = 48.dp).padding(horizontal = PageGutter),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                    ShellIcon(ShellIcons.Folder, null, Modifier.size(20.dp), if (name.startsWith(".")) ShellColors.TextLo else ShellColors.Amber)
                    Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (name.startsWith(".")) ShellColors.TextLo else ShellColors.TextHi)
                }
            }
        }
        ShellyButton({ choose(path) }, Modifier.fillMaxWidth().padding(PageGutter), enabled = problem == null) { Text("Use this folder") }
    }
}
