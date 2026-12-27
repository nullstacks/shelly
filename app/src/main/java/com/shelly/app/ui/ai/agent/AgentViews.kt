package com.shelly.app.ui.ai.agent

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.delay

/** Consecutive steps are shown together. [index] is the position of the first item in the run. */
internal data class AgentBlock(val index: Int, val item: AgentItem?, val steps: List<AgentStep>)

internal fun agentBlocks(items: List<AgentItem>): List<AgentBlock> = buildList {
    var start = 0
    var steps = mutableListOf<AgentStep>()
    fun flush() { if (steps.isNotEmpty()) add(AgentBlock(start, null, steps)); steps = mutableListOf() }
    items.forEachIndexed { index, item ->
        if (item is AgentItem.Step) { if (steps.isEmpty()) start = index; steps += item.step }
        else { flush(); add(AgentBlock(index, item, emptyList())) }
    }
    flush()
}

internal fun stepSummary(steps: List<AgentStep>): String {
    fun part(verb: String, count: Int, one: String, many: String) = if (count == 0) null else "$verb $count " + if (count == 1) one else many
    val worked = steps.filter { it.state == StepState.Done || it.state == StepState.Failed }
    val edits = worked.filter { it.state == StepState.Done && it.diff != null }
    val parts = listOfNotNull(
        part("ran", worked.count { it.tool == "run_command" }, "command", "commands"),
        part("edited", edits.map { it.title }.distinct().size, "file", "files"),
        part("looked at", worked.count { it.tool in setOf("read_file", "search", "read_terminal") }, "source", "sources"),
        (steps.size - worked.size).takeIf { it > 0 }?.let { "$it not run" },
    )
    return parts.joinToString(", ").replaceFirstChar { it.uppercaseChar() }.ifEmpty { "${steps.size} failed" }
}

@Composable
internal fun AgentSteps(block: AgentBlock, live: Boolean, revert: (Int) -> Unit) {
    var open by remember(block.index) { mutableStateOf(false) }
    val collapse = block.steps.size > 1 && !live && block.steps.all { it.finished }
    SurfaceCard {
        if (collapse) {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Hide steps" else "Show steps") { open = !open }
                .heightIn(min = 48.dp).padding(horizontal = CardInset, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                ShellIcon(ShellIcons.CheckCircle, null, Modifier.size(18.dp), ShellColors.TextLo)
                Text(stepSummary(block.steps), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                ShellIcon(if (open) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null, Modifier.size(18.dp), ShellColors.TextLo)
            }
        }
        if (!collapse || open) block.steps.forEachIndexed { offset, step ->
            if (offset > 0 || collapse) GroupDivider(CardInset + 18.dp + ItemGap)
            StepRow(step) { revert(block.index + offset) }
        }
    }
}

@Composable
private fun StepRow(step: AgentStep, revert: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val icon = when (step.tool) {
        "run_command" -> ShellIcons.Terminal
        "read_terminal" -> ShellIcons.Visibility
        "read_file" -> ShellIcons.Description
        "search" -> ShellIcons.Search
        else -> ShellIcons.Edit
    }
    val tint = when (step.state) {
        StepState.Failed -> ShellColors.Danger
        StepState.Waiting, StepState.Blocked, StepState.Declined, StepState.Stopped -> ShellColors.Amber
        StepState.Running -> ShellColors.Accent
        StepState.Done -> ShellColors.TextLo
    }
    val detail = step.output.isNotBlank() || step.diff != null || '\n' in step.title
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()
            .then(if (detail) Modifier.clickable(onClickLabel = if (open) "Hide output" else "Show output") { open = !open } else Modifier)
            .heightIn(min = 48.dp).padding(horizontal = CardInset, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
            ShellIcon(icon, null, Modifier.size(18.dp), tint)
            Text(step.title.replace('\n', ' '), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontFamily = if (step.tool in setOf("read_terminal", "search")) null else Mono,
                style = MaterialTheme.typography.bodySmall)
            val status = when {
                step.reverted -> "Reverted"
                step.state == StepState.Done && step.diff != null -> "+${step.diff.added} −${step.diff.removed}"
                step.state == StepState.Done -> ""
                step.state == StepState.Failed && step.exit != null -> "Exit ${step.exit}"
                else -> step.state.label
            }
            if (status.isNotEmpty()) Text(status, color = tint, maxLines = 1, style = MaterialTheme.typography.labelMedium)
            if (detail) ShellIcon(if (open) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null, Modifier.size(16.dp), ShellColors.TextLo)
        }
        if (open) Column(Modifier.fillMaxWidth().padding(start = CardInset, end = CardInset, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (step.tool == "run_command") CodeBox(step.title)
            step.diff?.let { DiffView(it) }
            if (step.output.isNotBlank()) CodeBox(step.output)
            if (step.undo != null) ShellyTextButton(revert) { Text("Revert this edit") }
        }
    }
}

@Composable
private fun CodeBox(text: String) {
    SelectionContainer {
        Text(text, Modifier.fillMaxWidth().clip(ControlShape).background(ShellColors.Ink)
            .heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(10.dp),
            fontFamily = Mono, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DiffView(diff: FileDiff) {
    Column(Modifier.fillMaxWidth().clip(ControlShape).background(ShellColors.Ink)
        .heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        // The person must be able to see everything they approve, so only truly huge edits are cut, and say so.
        for (line in diff.lines.take(2_000)) {
            val tint = when (line.kind) { '+' -> ShellColors.Online; '-' -> ShellColors.Danger; else -> ShellColors.TextLo }
            Text("${line.kind} ${line.text}",
                Modifier.fillMaxWidth().background(if (line.kind in "+-") tint.copy(alpha = .10f) else Color.Transparent).padding(horizontal = 10.dp),
                color = tint, fontFamily = Mono, style = MaterialTheme.typography.bodySmall)
        }
        if (diff.lines.size > 2_000) Text("${diff.lines.size - 2_000} more lines not shown", Modifier.padding(horizontal = 10.dp),
            color = ShellColors.Amber, style = MaterialTheme.typography.bodySmall)
    }
}

/** Replaces the composer while the agent waits, so the choice is always in reach. */
@Composable
internal fun ApprovalCard(request: Approval, maxHeight: androidx.compose.ui.unit.Dp, stop: () -> Unit) {
    var editing by remember(request) { mutableStateOf(false) }
    var command by remember(request) { mutableStateOf(request.command.orEmpty()) }
    var noting by remember(request) { mutableStateOf(false) }
    var note by remember(request) { mutableStateOf("") }
    val tint = if (request.danger) ShellColors.Danger else ShellColors.Accent
    Surface(Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 10.dp).heightIn(max = maxHeight)
        .semantics { liveRegion = LiveRegionMode.Polite },
        color = ShellColors.Surface, shape = CardShape, shadowElevation = 4.dp,
        border = BorderStroke(1.dp, if (request.danger) ShellColors.Danger else CardBorder)) {
        Column(Modifier.padding(bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = CardInset, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ShellIcon(if (request.danger) ShellIcons.Warning else ShellIcons.GppGood, null, Modifier.size(20.dp), tint)
                Text(when (request.tool) {
                    "run_command" -> "Run this command?"
                    "edit_file", "write_file" -> "Save this edit?"
                    else -> "Read this?"
                }, Modifier.weight(1f).padding(start = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                ShellyIconButton(stop) { ShellIcon(ShellIcons.Stop, "Stop agent") }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = CardInset),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${request.host} · ${request.folder}", color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                if (request.reason.isNotEmpty()) Text(request.reason, style = MaterialTheme.typography.bodyMedium,
                    color = if (request.danger) ShellColors.Danger else ShellColors.TextLo)
                if (editing) ShellyField(command, { command = it }, Modifier.fillMaxWidth(), label = { Text("Command") }, maxLines = 6,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono), shape = ControlShape)
                else SelectionContainer {
                    Text(request.subject, Modifier.fillMaxWidth().clip(ControlShape).background(ShellColors.Ink).padding(10.dp),
                        fontFamily = Mono, style = MaterialTheme.typography.bodySmall)
                }
                request.diff?.let { DiffView(it) }
                if (noting) ShellyField(note, { note = it.take(1_000) }, Modifier.fillMaxWidth(), label = { Text("Note for the agent") },
                    maxLines = 3, shape = ControlShape)
                Row {
                    if (request.command != null && !editing) ShellyTextButton({ editing = true }) { Text("Edit") }
                    if (!noting) ShellyTextButton({ noting = true }) { Text("Decline with a note") }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = CardInset).padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                ShellySecondaryButton({ request.decide(Decision.Decline(note)) }, Modifier.weight(1f)) { Text("Decline") }
                ShellyButton({ request.decide(Decision.Allow(command.takeIf { editing && it != request.command })) },
                    Modifier.weight(1f), enabled = !editing || (command.isNotBlank() && !hasHiddenCharacters(command))) { Text("Allow once") }
            }
        }
    }
}

@Composable
internal fun AgentStatus(run: AgentRun) {
    val current = (run.items.lastOrNull() as? AgentItem.Step)?.step?.takeIf { it.state == StepState.Running }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(current != null) { while (current != null) { now = System.currentTimeMillis(); delay(1_000) } }
    Row(Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
        ShellyProgress(Modifier.size(20.dp))
        val seconds = current?.let { ((now - it.startedAt) / 1_000).coerceAtLeast(0) } ?: 0
        Text(if (current == null) "Thinking…" else "Working on ${run.host.label}" + if (seconds >= 2) " · ${seconds}s" else "",
            color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun LevelPicker(run: AgentRun) {
    var open by remember { mutableStateOf(false) }
    val level = run.level
    val tint = when (level) { AgentLevel.ReadOnly -> ShellColors.Online; AgentLevel.Ask -> ShellColors.Accent; AgentLevel.Auto -> ShellColors.Amber }
    Box {
        ShellyTextButton({ open = true }) {
            Text(when (level) { AgentLevel.ReadOnly -> "Read only"; AgentLevel.Ask -> "Ask"; AgentLevel.Auto -> "Auto" },
                Modifier.semantics { contentDescription = "Approval level: ${level.title}" }, color = tint, maxLines = 1)
            ShellIcon(ShellIcons.compact(ShellIcons.ExpandMore), null, Modifier.size(16.dp), tint)
        }
        ShellyMenu(open, { open = false }) {
            for (option in AgentLevel.entries) ShellyMenuItem(
                text = {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(option.title, fontWeight = if (option == level) FontWeight.SemiBold else null)
                        Text(if (option > run.limit) "Not available on this host." else option.hint,
                            color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                    }
                },
                onClick = { open = false; run.chosen = option },
                trailingIcon = { if (option == level) ShellIcon(ShellIcons.Check, "Selected") },
                enabled = option <= run.limit,
            )
        }
    }
}
