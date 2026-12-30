@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.shelly.app.ui.agents

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.agents.*
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.launch

/** Only messages still held by this phone can be edited. A duplicate has its own identity. */
internal class FollowUps {
    class Entry(val text: String)
    private val held = mutableStateListOf<Entry>()
    val entries: List<Entry> get() = held

    fun save(text: String, original: Entry? = null): Boolean {
        val value = text.trim()
        if (value.isEmpty() || value.length > 60_000 || value.startsWith('/') || value.startsWith('!')) return false
        if (original == null) held.add(Entry(value))
        else {
            val index = held.indexOf(original)
            if (index < 0) return false
            held[index] = Entry(value)
        }
        return true
    }

    fun moveUp(entry: Entry) {
        val index = held.indexOf(entry)
        if (index > 0) held.add(index - 1, held.removeAt(index))
    }

    fun remove(entry: Entry) = held.remove(entry)
}

internal fun controls(kind: AgentKind): List<SlashCommand> = buildList {
    fun option(name: String, label: String) { add(SlashCommand(name, label, true)) }
    when (kind) {
        AgentKind.Codex -> {
            option("model", "Model and reasoning effort")
            option("fork", "Fork conversation")
        }
        AgentKind.Claude -> {
            option("model", "Choose a model")
            option("effort", "Reasoning effort")
            option("branch", "Fork conversation")
        }
        AgentKind.Pi -> {
            option("model", "Choose a model")
            option("thinking", "Thinking level")
        }
        AgentKind.OpenCode -> option("models", "Choose a model")
        else -> Unit
    }
}

@Composable
internal fun FollowUpBar(desk: AgentDesk, session: AgentSession, terminal: () -> Unit) {
    var show by remember(desk) { mutableStateOf(false) }
    val entries = desk.followUps.entries
    Row(Modifier.fillMaxWidth().clickable { show = true }.heightIn(min = 48.dp).padding(horizontal = PageGutter),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Up next · ${entries.size}", color = ShellColors.Accent, style = MaterialTheme.typography.labelLarge)
        Text(entries.firstOrNull()?.text.orEmpty(), Modifier.weight(1f), color = ShellColors.TextLo,
            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (show) ChatControls(desk, session, terminal) { show = false }
}

@Composable
internal fun ChatControls(desk: AgentDesk, session: AgentSession, terminal: () -> Unit, dismiss: () -> Unit) {
    val queue = desk.followUps
    val scope = rememberCoroutineScope()
    var editing by remember(queue) { mutableStateOf<FollowUps.Entry?>(null) }
    var text by remember(queue) { mutableStateOf("") }
    var fork by remember(queue) { mutableStateOf<SlashCommand?>(null) }
    val available = session.online && !desk.sending && session.ask == null &&
        session.state in listOf(AgentState.Working, AgentState.Done, AgentState.Ready, AgentState.Open)
    fun submit(message: String, entry: FollowUps.Entry? = null) {
        if (!available) return
        scope.launch {
            if (desk.sendText(session.pane, message)) {
                if (entry != null) queue.remove(entry) else terminal()
                dismiss()
            } else if (!desk.sending) dismiss()
        }
    }
    ShellySheet({ if (!desk.sending) dismiss() }) {
        SheetHeader("Chat controls", "Done") { if (!desk.sending) dismiss() }
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = PageGutter).padding(bottom = 18.dp)) {
            val draft = desk.draft.text.trim()
            val canHold = draft.isNotEmpty() && desk.quotes.isEmpty() && desk.uploads.none { !it.typed } &&
                draft.length <= 60_000 && !draft.startsWith('/') && !draft.startsWith('!')
            val idle = available && session.state != AgentState.Working && editing == null
            val commands = controls(session.kind)
            if (commands.isNotEmpty()) {
                SectionLabel(session.model ?: session.kind.label, topPadding = 14.dp)
                Surface(Modifier.fillMaxWidth(), color = ShellColors.Raised, contentColor = ShellColors.TextHi, shape = CardShape) {
                    Column {
                        commands.forEachIndexed { index, command ->
                            if (index > 0) GroupDivider()
                            val branching = command.name == "fork" || command.name == "branch"
                            Row(Modifier.fillMaxWidth().clickable(enabled = idle) {
                                if (branching) fork = if (fork == command) null else command
                                else submit("/" + command.name)
                            }.heightIn(min = 54.dp).padding(horizontal = CardInset, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                                ShellIcon(if (branching) ShellIcons.GitBranch else ShellIcons.Tune, null,
                                    Modifier.size(21.dp), if (idle) ShellColors.Accent else ShellColors.TextLo)
                                Text(command.detail, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                                    color = if (idle) ShellColors.TextHi else ShellColors.TextLo)
                                ShellIcon(if (fork == command) ShellIcons.KeyboardArrowDown else ShellIcons.KeyboardArrowRight,
                                    null, Modifier.size(18.dp), ShellColors.TextLo)
                            }
                            if (fork == command) {
                                Column(Modifier.padding(horizontal = CardInset).padding(bottom = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Both conversations use the same project files. You can resume the original later.",
                                        color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
                                    ShellyButton({ submit("/" + command.name) }, Modifier.fillMaxWidth(), enabled = idle) { Text("Create fork") }
                                }
                            }
                        }
                    }
                }
                if (!idle && editing == null) Text(if (session.online) "Available when the agent is idle." else "Reconnect to use these controls.",
                    Modifier.padding(top = 6.dp, start = 4.dp), color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
            }
            SectionLabel("Up next")
            Surface(Modifier.fillMaxWidth(), color = ShellColors.Raised, contentColor = ShellColors.TextHi, shape = CardShape) {
                Column {
                    if (canHold) {
                        Row(Modifier.fillMaxWidth().clickable(enabled = !desk.sending && editing == null) {
                            if (queue.save(draft)) desk.draft = TextFieldValue()
                        }.heightIn(min = 52.dp).padding(horizontal = CardInset),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                            ShellIcon(ShellIcons.Add, null, Modifier.size(21.dp), ShellColors.Accent)
                            Text("Hold current draft", color = ShellColors.Accent, style = MaterialTheme.typography.bodyLarge)
                        }
                    } else if (queue.entries.isEmpty()) {
                        Text(if (draft.isEmpty()) "Type a message in chat to hold it here." else "Only plain text messages can be held.",
                            Modifier.padding(CardInset), color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
                    }
                    queue.entries.forEachIndexed { index, entry ->
                        key(entry) {
                            if (canHold || index > 0) GroupDivider(48.dp)
                            if (editing === entry) {
                                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    ShellyField(text, { text = it.take(60_000) }, Modifier.fillMaxWidth(),
                                        label = { Text("Follow-up") }, maxLines = 6)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        ShellyTextButton({ editing = null }) { Text("Cancel") }
                                        ShellyTextButton({ if (queue.save(text, entry)) editing = null },
                                            enabled = text.isNotBlank() && !text.trimStart().startsWith('/') &&
                                                !text.trimStart().startsWith('!')) { Text("Save") }
                                    }
                                }
                            } else {
                                FollowUpRow(index, entry.text, editing == null && !desk.sending, available,
                                    edit = { fork = null; editing = entry; text = entry.text },
                                    moveUp = { queue.moveUp(entry) }, remove = { queue.remove(entry) },
                                    send = { submit(entry.text, entry) })
                            }
                        }
                    }
                }
            }
            if (queue.entries.isNotEmpty()) Text("Tap to edit. Closing Shelly may clear unsent drafts.",
                Modifier.padding(horizontal = 4.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
        }
    }
}

@Composable
private fun FollowUpRow(
    index: Int, message: String, enabled: Boolean, available: Boolean,
    edit: () -> Unit, moveUp: () -> Unit, remove: () -> Unit, send: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(enabled = enabled, onClickLabel = "Edit follow-up") { edit() }
            .heightIn(min = 64.dp).padding(start = 12.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(24.dp).background(ShellColors.Accent.copy(alpha = .12f), CircleShape),
                contentAlignment = Alignment.Center) {
                Text("${index + 1}", style = MaterialTheme.typography.labelMedium, color = ShellColors.Accent)
            }
            Text(message, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        Box {
            ShellyIconButton({ menu = true }, enabled = enabled) {
                ShellIcon(ShellIcons.MoreHoriz, "Follow-up actions", Modifier.size(20.dp), ShellColors.TextLo)
            }
            ShellyMenu(menu, { menu = false }) {
                ShellyMenuItem({ Text("Edit follow-up") }, { menu = false; edit() },
                    leadingIcon = { ShellIcon(ShellIcons.Edit, null) })
                if (index > 0) ShellyMenuItem({ Text("Move up") }, { menu = false; moveUp() },
                    leadingIcon = { ShellIcon(ShellIcons.ArrowUpward, null) })
                ShellyMenuItem({ Text("Remove follow-up", color = ShellColors.Danger) },
                    { menu = false; remove() }, leadingIcon = { ShellIcon(ShellIcons.Delete, null, tint = ShellColors.Danger) })
            }
        }
        ShellyIconButton({ send() }, enabled = enabled && available) {
            Box(Modifier.size(30.dp).background(if (enabled && available) ShellColors.Accent else ShellColors.Outline, CircleShape),
                contentAlignment = Alignment.Center) {
                ShellIcon(ShellIcons.ArrowUpward, "Send now", Modifier.size(18.dp), ShellColors.Ink)
            }
        }
    }
}
