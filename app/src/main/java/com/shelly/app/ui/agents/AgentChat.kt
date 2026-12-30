package com.shelly.app.ui.agents

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shelly.app.data.agents.*
import com.shelly.app.ui.ai.Answer
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.launch

/** One entry on the page: a message, or a run of steps. */
internal data class ChatBlock(val id: String, val item: ChatItem?, val steps: List<ChatItem.Step> = emptyList())

/** The subagent a tapped step belongs to. */
internal val LocalSubagent = compositionLocalOf<((SubAgent) -> Unit)?> { null }

internal fun chatBlocks(items: List<ChatItem>): List<ChatBlock> = buildList {
    // Only the latest checklist is worth a card. Earlier ones are steps on the way.
    val latest = items.lastOrNull { it is ChatItem.Tasks }
    var tasks: ChatItem.Step? = null
    var steps = mutableListOf<ChatItem.Step>()
    fun flush() { if (steps.isNotEmpty()) add(ChatBlock("steps-" + steps.first().id, null, steps)); steps = mutableListOf() }
    for (item in items) {
        if (item is ChatItem.Step) steps += item
        else if (item is ChatItem.Tasks && item !== latest) {
            // Several changes in a row are one.
            if (steps.lastOrNull() === tasks && tasks != null) steps.removeAt(steps.lastIndex)
            foldedTasks(item).let { tasks = it; steps += it }
        }
        // An empty thought only says that there was one. It shouldn't split a run of steps.
        else if (item !is ChatItem.Thought || item.text.isNotBlank()) { flush(); add(ChatBlock(item.id, item)) }
    }
    flush()
}

internal fun summary(steps: List<ChatItem.Step>): String {
    fun part(verb: String, count: Int, one: String, many: String) = if (count == 0) null else "$verb $count " + if (count == 1) one else many
    val edits = steps.filter { it.kind == StepKind.Edit && !it.failed }
    val counted = setOf(StepKind.Command, StepKind.Edit, StepKind.Read, StepKind.Search, StepKind.Web)
    return listOfNotNull(
        part("ran", steps.count { it.kind == StepKind.Command }, "command", "commands"),
        part("edited", edits.map { it.input }.distinct().size, "file", "files"),
        part("looked at", steps.count { it.kind == StepKind.Read || it.kind == StepKind.Search || it.kind == StepKind.Web }, "source", "sources"),
        part("took", steps.count { it.kind !in counted }, "other step", "other steps"),
    ).joinToString(", ").replaceFirstChar { it.uppercaseChar() }
}

@Composable
internal fun AgentChat(desk: AgentDesk, session: AgentSession, padding: PaddingValues, modifier: Modifier = Modifier) {
    var opened by remember(desk, session.pane.folder) { mutableStateOf<String?>(null) }
    opened?.let { path ->
        AgentFile(rememberAgentFiles(session.hostId), desk.link, session, path) {
            opened = null
            desk.refreshGit()
        }
    }
    var catchUp by rememberCatchUp(desk, session)
    val blocks = remember(desk.items) { chatBlocks(desk.items).asReversed() }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress to (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 120) }
            .collect { (moving, bottom) -> if (moving || bottom) follow = bottom }
    }
    LaunchedEffect(blocks, desk.pending.size, catchUp) { if (follow) list.scrollToItem(0) }
    Box(modifier) {
        if (blocks.isEmpty() && desk.pending.isEmpty()) Column(Modifier.align(Alignment.Center).padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!desk.loaded && session.state != AgentState.Ready && session.state != AgentState.Open) {
                ShellySkeleton("Loading the conversation…", SkeletonKind.Reply, Modifier.padding(horizontal = PageGutter))
            } else if (desk.loaded && (desk.reader?.rows ?: 0) > 20) WorkspaceEmpty(ShellIcons.SearchOff, "Can’t show this conversation",
                "This version of ${session.kind.label} saves it in a way Shelly doesn’t know yet. Use the terminal instead.")
            else if (session.state == AgentState.Ended) WorkspaceEmpty(Pose.Home, "No messages yet", "${session.kind.label} ended before the conversation began.")
            else WorkspaceEmpty(Pose.Home, "Ready in ${session.pane.project}", "Tell ${session.kind.label} what to do.")
        }
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = padding, reverseLayout = true, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)) {
            catchUp?.let { update ->
                item(key = "catch-up") {
                    SurfaceCard(Modifier.padding(horizontal = PageGutter)) {
                        ShellyListRow("Since you left", update.label, Modifier.clickable(onClickLabel = "Jump to first update") {
                            val block = blocks.indexOfFirst { it.id == update.first || it.steps.any { step -> step.id == update.first } }
                            if (block >= 0) {
                                follow = false
                                scope.launch {
                                    val offset = desk.pending.size + if (session.state == AgentState.Working) 1 else 0
                                    list.scrollToItem(block + offset + 1)
                                }
                            }
                        }) {
                            ShellyIconButton({ catchUp = null }) { ShellIcon(ShellIcons.Close, "Dismiss summary") }
                        }
                    }
                }
            }
            if (session.state == AgentState.Working) item(key = "working") {
                val time = elapsed(session.report?.at ?: 0)
                val step = (desk.items.lastOrNull() as? ChatItem.Step)?.takeIf { !it.done }
                Row(Modifier.padding(horizontal = PageGutter, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShellyProgress(Modifier.size(16.dp))
                    Text(listOf(if (step?.kind == StepKind.Command) "Running a command" else "Working", time).filter(String::isNotEmpty).joinToString(" · "),
                        color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                }
            }
            items(desk.pending.asReversed()) { text -> // no key: the same text may be waiting twice
                PromptBubble(text, emptyList(), if (session.state == AgentState.Working) "Queued" else "Sending…") }
            items(blocks, key = { it.id }, contentType = { it.item?.javaClass ?: ChatBlock::class.java }) { block ->
                val live = block === blocks.firstOrNull() && session.state == AgentState.Working
                ChatRow(block, live) { opened = it }
            }
        }
        if (!follow && blocks.isNotEmpty()) ShellyFilledIconButton({ follow = true; scope.launch { list.scrollToItem(0) } },
            Modifier.align(Alignment.BottomEnd).padding(end = PageGutter, bottom = 12.dp)) { ShellIcon(ShellIcons.VerticalAlignBottom, "Jump to latest") }
    }
}

@Composable
internal fun ChatRow(block: ChatBlock, live: Boolean, openFile: ((String) -> Unit)? = null) {
    val banner = LocalBanner.current
    when (val item = block.item) {
        is ChatItem.Prompt -> PromptBubble(item.text, item.images, null)
        is ChatItem.Reply -> Column(Modifier.fillMaxWidth().padding(horizontal = PageGutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val scope = rememberCoroutineScope()
            val folder = LocalPictures.current?.folder.orEmpty()
            for (part in remember(item.text) { replyParts(item.text) }) {
                val place = (part as? ReplyImage)?.ref(folder)
                if (place != null) AgentImage(place, part.label)
                else Answer(if (part is ReplyImage) "![${part.label}](${part.place})" else part as String, true, { code ->
                    scope.launch {
                        val saved = runCatching { com.shelly.app.di.ServiceLocator.repo.saveSnippet(com.shelly.app.data.Snippet(java.util.UUID.randomUUID().toString(), code.lineSequence().first().take(48), code)) }
                        banner(if (saved.isSuccess) "Saved to Snippets" else "Couldn’t save the snippet.")
                    }
                }, null, null, banner)
            }
            if (openFile != null) ReplyFiles(item.text, folder, openFile)
        }
        is ChatItem.Thought -> Quiet("Thought", item.text)
        is ChatItem.Shell -> ShellRow(item)
        is ChatItem.Tasks -> TasksCard(item)
        is ChatItem.Plan -> SurfaceCard(Modifier.padding(horizontal = PageGutter)) {
            Column(Modifier.padding(CardInset), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShellIcon(ShellIcons.Description, null, Modifier.size(20.dp), ShellColors.Accent)
                    Text("Proposed plan", style = MaterialTheme.typography.titleSmall)
                }
                Answer(item.text, false, {}, null, null) {}
            }
        }
        is ChatItem.Notice -> if (item.quiet) Text(item.text, Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 4.dp), color = ShellColors.TextLo,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelMedium)
        else Text(item.text, Modifier.fillMaxWidth().padding(horizontal = PageGutter), color = ShellColors.Amber, style = MaterialTheme.typography.bodySmall)
        is ChatItem.Step, null -> Steps(block, live)
    }
}

/** Your own command, with what it printed. */
@Composable
private fun ShellRow(item: ChatItem.Shell) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        PromptBubble("!" + item.command, emptyList(), null)
        StepRow(ChatItem.Step(item.id, StepKind.Command, "Output", item.output.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().ifEmpty { if (item.done) "Nothing printed" else "" }, item.command, item.output,
            item.done, item.failed), Modifier, !item.done)
    }
}

@Composable
private fun PromptBubble(raw: String, stored: List<String>, note: String?) {
    val (text, attached) = remember(raw) { splitImages(raw) }
    val images = stored + (attached - stored.toSet())
    Column(Modifier.fillMaxWidth().padding(start = 48.dp, end = PageGutter), horizontalAlignment = Alignment.End) {
        Column(Modifier.alpha(if (note == null) 1f else .7f).clip(CardShape).background(ShellColors.AccentSurface).padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (text.isNotBlank()) {
                var open by remember(text) { mutableStateOf(false) }
                val long = text.length > 900 || text.count { it == '\n' } > 14
                SelectionContainer { Text(text, maxLines = if (long && !open) 10 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge) }
                if (long) ShellyTextButton({ open = !open }) { Text(if (open) "Show less" else "Show all") }
            }
            AgentImages(images, Modifier.padding(top = if (text.isBlank()) 0.dp else 8.dp))
        }
        if (note != null) Text(note, Modifier.padding(top = 2.dp, end = 4.dp), color = ShellColors.TextLo, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Quiet(label: String, text: String) {
    var open by remember(text) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Hide thinking" else "Show thinking") { open = !open }.heightIn(min = 48.dp).padding(horizontal = PageGutter),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
            ShellIcon(if (open) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null, Modifier.size(16.dp), ShellColors.TextLo)
        }
        if (open) SelectionContainer { Text(text, Modifier.padding(horizontal = PageGutter), color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Steps(block: ChatBlock, live: Boolean) {
    var open by remember(block.id) { mutableStateOf(false) }
    val collapse = block.steps.size > 2 && !live && block.steps.all { it.done }
    val failed = block.steps.filter { it.failed && !it.declined }
    Column(Modifier.fillMaxWidth()) {
        if (collapse) StepLine(ShellIcons.CheckCircle, summary(block.steps), "", if (failed.isEmpty()) "" else "${failed.size} failed", ShellColors.TextLo, open) { open = !open }
        val shown = if (!collapse || open) block.steps else failed.takeLast(3)
        for (step in shown) key(step.id) { StepRow(step, Modifier.padding(start = if (collapse) 12.dp else 0.dp), live) }
    }
}

@Composable
private fun StepLine(icon: androidx.compose.ui.graphics.vector.ImageVector, verb: String, target: String, status: String, tint: androidx.compose.ui.graphics.Color,
    open: Boolean?, modifier: Modifier = Modifier, busy: Boolean = false, toggle: () -> Unit) {
    Row(modifier.fillMaxWidth().then(if (open != null) Modifier.clickable(onClickLabel = if (open) "Hide details" else "Show details", onClick = toggle) else Modifier)
        .heightIn(min = 48.dp).padding(horizontal = PageGutter), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShellIcon(icon, null, Modifier.size(18.dp), tint)
        Text(verb, maxLines = 1, style = MaterialTheme.typography.bodySmall)
        Text(inOrder(target.replace('\n', ' ')), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = ShellColors.TextLo, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        if (busy) ShellyProgress(Modifier.size(14.dp))
        else if (status.isNotEmpty()) Text(status, color = if (tint == ShellColors.Danger) tint else ShellColors.TextLo, maxLines = 1, style = MaterialTheme.typography.labelMedium)
        if (open != null) ShellIcon(if (open) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null, Modifier.size(16.dp), ShellColors.TextLo)
    }
}

@Composable
private fun StepRow(step: ChatItem.Step, modifier: Modifier, live: Boolean) {
    var open by remember { mutableStateOf(false) }
    val icon = when (step.kind) {
        StepKind.Command -> ShellIcons.Terminal
        StepKind.Edit -> ShellIcons.Edit
        StepKind.Read -> ShellIcons.Description
        StepKind.Search -> ShellIcons.Search
        StepKind.Web -> ShellIcons.Language
        StepKind.Task -> ShellIcons.AltRoute
        StepKind.Plan -> ShellIcons.Description
        StepKind.Other -> ShellIcons.Wrench
    }
    val status = when {
        step.declined -> "Declined"
        step.failed -> "Failed"
        step.diff.isNotEmpty() -> "+${step.added} −${step.removed}"
        else -> ""
    }
    val detail = step.output.isNotBlank() || step.diff.isNotEmpty() || step.input.isNotBlank() && step.input != step.target || step.target.length > 30
    Column(modifier) {
        StepLine(icon, step.verb, step.target, status, if (step.failed && !step.declined) ShellColors.Danger else ShellColors.TextLo, if (detail) open else null, busy = !step.done && live || step.agents.any { it.running }) { open = !open }
        AgentImages(step.images, Modifier.padding(horizontal = PageGutter).padding(bottom = 8.dp))
        val openAgent = LocalSubagent.current
        if (openAgent != null) for (agent in step.agents) if (agent.ref.isNotEmpty())
            ShellyTextButton({ openAgent(agent) }, Modifier.padding(start = PageGutter - 10.dp)) {
                Text(if (step.agents.size == 1) "Open its conversation" else agent.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ShellIcon(ShellIcons.KeyboardArrowRight, null, Modifier.size(18.dp))
            }
        if (open) Column(Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val head = step.input.ifEmpty { step.target }
            if (head.isNotBlank()) CodeBox(head)
            if (step.diff.isNotEmpty()) ShellyDiffBox(step.diff, step.input)
            if (step.output.isNotBlank() && (step.diff.isEmpty() || step.failed)) CodeBox(step.output)
        }
    }
}

@Composable
private fun CodeBox(text: String, max: Dp = 260.dp) {
    SelectionContainer {
        Text(text, Modifier.fillMaxWidth().clip(ControlShape).background(ShellColors.Surface).heightIn(max = max).verticalScroll(rememberScrollState()).padding(10.dp),
            fontFamily = Mono, style = MaterialTheme.typography.bodySmall.leftToRight())
    }
}
