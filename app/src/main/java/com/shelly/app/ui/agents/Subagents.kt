@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.shelly.app.ui.agents

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.agents.*
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.delay

/** Those with a conversation to open: running ones first, then the latest. */
internal fun subagents(items: List<ChatItem>): List<SubAgent> =
    items.filterIsInstance<ChatItem.Step>().flatMap { it.agents }.filter { it.ref.isNotEmpty() }.asReversed().sortedByDescending { it.running }

@Composable
internal fun AgentsPill(all: List<SubAgent>, modifier: Modifier = Modifier, open: () -> Unit) {
    val running = all.count { it.running }
    // Messages scroll behind it, so it needs a solid background.
    Surface(modifier, color = ShellColors.Surface, shape = CircleShape, shadowElevation = 4.dp, border = BorderStroke(1.dp, CardBorder)) { ShellyTextButton(open) {
        if (running > 0) ShellyProgress(Modifier.size(14.dp)) else ShellIcon(ShellIcons.AltRoute, null, Modifier.size(16.dp))
        Text(if (running > 0) "$running ${if (running == 1) "agent" else "agents"} running" else if (all.size == 1) "1 agent" else "${all.size} agents",
            Modifier.padding(start = 6.dp), maxLines = 1, style = MaterialTheme.typography.labelMedium)
    } }
}

/** Subagents of this conversation. [first] opens one of them at once. */
@Composable
internal fun SubagentSheet(desk: AgentDesk, session: AgentSession, file: String, first: SubAgent?, dismiss: () -> Unit) {
    // Each entry is a subagent and the conversation it was started from.
    var path by remember { mutableStateOf(listOfNotNull(first?.let { it to file })) }
    ShellySheet(dismiss, pages = true) {
        val now = path.lastOrNull()
        if (now == null) {
            SheetHeader("Agents", "Done", dismiss)
            val all = subagents(desk.items)
            val finished = all.filter { !it.running }
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(bottom = 24.dp)) {
                val running = all - finished.toSet()
                if (running.isNotEmpty()) item { SectionLabel("Running") }
                items(running) { AgentRow(it) { path = listOf(it to file) } }
                if (finished.isNotEmpty()) item { SectionLabel("Finished") }
                items(finished) { AgentRow(it) { path = listOf(it to file) } }
            }
        } else {
            // It may finish while its conversation is open.
            val agent = if (path.size == 1) subagents(desk.items).firstOrNull { it.title == now.first.title && (it.ref == now.first.ref || now.first.ref.startsWith("tool:")) } ?: now.first else now.first
            BackHandler { path = path.dropLast(1); if (path.isEmpty() && first != null) dismiss() }
            key(now.first.ref) {
                Conversation(desk, session, agent, now.first.ref, now.second, { path = path.dropLast(1); if (path.isEmpty() && first != null) dismiss() }) { child, from -> path = path + (child to from) }
            }
        }
    }
}

@Composable
private fun AgentRow(agent: SubAgent, open: () -> Unit) {
    ShellyListRow(agent.title, if (agent.running) "Running" else "Finished", Modifier.clickable(onClick = open), padding = PaddingValues(horizontal = PageGutter, vertical = 10.dp), leading = {
        Box(Modifier.size(RowIcon), contentAlignment = Alignment.Center) {
            if (agent.running) ShellyProgress(Modifier.size(20.dp)) else ShellIcon(ShellIcons.CheckCircle, null, Modifier.size(22.dp), ShellColors.Online)
        }
    }) { ShellIcon(ShellIcons.KeyboardArrowRight, null, Modifier.size(20.dp), ShellColors.TextLo) }
}

@Composable
private fun ColumnScope.Conversation(desk: AgentDesk, session: AgentSession, agent: SubAgent, ref: String, from: String, back: () -> Unit, open: (SubAgent, String) -> Unit) {
    var file by remember { mutableStateOf<String?>(null) }
    var items by remember { mutableStateOf(emptyList<ChatItem>()) }
    var model by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(ref, from) {
        // The record of a subagent that has just started takes a moment to appear.
        while (file == null) {
            file = try { desk.link.child(from, ref) } catch (failure: kotlinx.coroutines.CancellationException) { throw failure } catch (_: Exception) { null }
            if (file == null) { loaded = true; delay(2_000) }
        }
        desk.link.conversation(session.kind, file!!, inside = true, waiting = { loaded = true }) { reader, all -> items = all; model = reader.model; loaded = true }
    }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = PageGutter), verticalAlignment = Alignment.CenterVertically) {
        ShellyIconButton(back) { ShellIcon(ShellIcons.ArrowBack, "Back") }
        Column(Modifier.weight(1f)) {
            Text(agent.title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Text(listOfNotNull(if (agent.running) "Running" else "Finished", model).joinToString(" · "), color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        if (agent.running) ShellyProgress(Modifier.size(18.dp))
    }
    val blocks = remember(items) { chatBlocks(items).asReversed() }
    if (blocks.isEmpty()) Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        if (!loaded) ShellyProgress(Modifier.size(28.dp))
        else Text(if (agent.running) "Nothing here yet." else "This agent’s conversation is no longer on the host.", Modifier.padding(24.dp), color = ShellColors.TextLo)
    } else CompositionLocalProvider(LocalPictures provides PictureSource(desk.pictures, file.orEmpty(), session.pane.folder), LocalSubagent provides { open(it, file.orEmpty()) }) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f), rememberLazyListState(), contentPadding = PaddingValues(vertical = 12.dp), reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)) {
            items(blocks, key = { it.id }) { ChatRow(it, agent.running && it === blocks.first()) }
        }
    }
}
