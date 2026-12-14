package com.shelly.app.ui.library

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.CommandRecord
import com.shelly.app.data.CommandSource
import com.shelly.app.data.ShellRepository
import com.shelly.app.data.Snippet
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(repo: ShellRepository, initialHostId: String?, onSettings: () -> Unit, onBack: () -> Unit) {
    val history by repo.history.collectAsStateWithLifecycle()
    val settings by repo.settings.collectAsStateWithLifecycle()
    val hosts by repo.hosts.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbars = remember { SnackbarHostState() }
    var hostFilter by rememberSaveable { mutableStateOf(initialHostId) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var hostMenu by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<CommandRecord?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    // Hosts that appear in history, including ones since deleted, so old entries stay filterable.
    val historyHosts = remember(history) { history.distinctBy { it.hostId }.map { it.hostId to it.hostLabel } }
    val filterLabel = hostFilter?.let { id -> hosts.firstOrNull { it.id == id }?.label ?: historyHosts.firstOrNull { it.first == id }?.second }
    val shown = remember(history, hostFilter, query) {
        val term = query.trim()
        history.filter { (hostFilter == null || it.hostId == hostFilter) && (term.isEmpty() || it.command.contains(term, true)) }
    }
    val days = remember(shown) {
        val zone = ZoneId.systemDefault()
        shown.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }.values.toList()
    }

    fun failed(error: Throwable, fallback: String) {
        if (error is CancellationException) throw error
        scope.launch { snackbars.showSnackbar(error.message ?: fallback) }
    }

    ScreenScaffold(
        "Command history",
        compact = true,
        navigationIcon = { WorkspaceBack(onBack) },
        actions = {
            if (history.isNotEmpty()) {
                IconButton({ searching = !searching; if (!searching) query = "" }) {
                    Icon(if (searching) Icons.Rounded.Close else Icons.Rounded.Search, if (searching) "Close search" else "Search commands")
                }
                IconButton({ confirmClear = true }) { Icon(Icons.Rounded.DeleteSweep, "Clear history") }
            }
        },
        snackbarHost = { SnackbarHost(snackbars) },
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = PageGutter, top = DetailTopInset, end = PageGutter, bottom = LocalDockInset.current + 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!settings.recordHistory) item {
                SurfaceCard {
                    Row(
                        Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Rounded.PauseCircle, null, tint = ShellColors.Amber)
                        Text("Recording is off. New commands are not saved.", Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium)
                        TextButton(onSettings) { Text("Settings") }
                    }
                }
            }
            if (searching) item { SearchField(query, { query = it }, "Search commands") }
            if (historyHosts.size > 1 || hostFilter != null) item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        FilterChip(
                            selected = hostFilter != null,
                            onClick = { hostMenu = true },
                            label = { Text(filterLabel ?: "All hosts", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Rounded.Dns, null, Modifier.size(18.dp)) },
                            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp)) },
                            shape = ControlShape,
                        )
                        DropdownMenu(hostMenu, { hostMenu = false }) {
                            DropdownMenuItem({ Text("All hosts") }, { hostFilter = null; hostMenu = false },
                                trailingIcon = { if (hostFilter == null) Icon(Icons.Rounded.Check, "Selected") })
                            historyHosts.forEach { (id, label) ->
                                val name = hosts.firstOrNull { it.id == id }?.label ?: label
                                DropdownMenuItem({ Text(name) }, { hostFilter = id; hostMenu = false },
                                    trailingIcon = { if (hostFilter == id) Icon(Icons.Rounded.Check, "Selected") })
                            }
                        }
                    }
                    Text(countLabel(shown.size, "command"), Modifier.align(Alignment.CenterVertically),
                        color = ShellColors.TextLo, style = MaterialTheme.typography.labelLarge)
                }
            }
            when {
                history.isEmpty() -> item {
                    WorkspaceEmpty(Icons.Rounded.History, "No commands yet",
                        "Commands you run in a terminal appear here. Start a command with a space to keep it out of history.",
                        Modifier.padding(top = 48.dp))
                }
                shown.isEmpty() -> item {
                    WorkspaceEmpty(Icons.Rounded.SearchOff, "No matching commands", "Try a different search or host.")
                }
            }
            days.forEach { records ->
                stickyHeader(key = "day-${records.first().at}") {
                    Text(
                        historyDay(records.first().at),
                        Modifier.fillMaxWidth().background(ShellColors.Ink).padding(top = 10.dp, bottom = 4.dp),
                        color = ShellColors.TextLo, style = MaterialTheme.typography.titleSmall,
                    )
                }
                items(records, key = CommandRecord::id) { record ->
                    CommandRow(record, filterLabel == null) { selected = record }
                }
            }
        }
    }

    selected?.let { record ->
        ModalBottomSheet({ selected = null }, containerColor = ShellColors.Surface) {
            Column(Modifier.padding(bottom = 16.dp)) {
                Column(Modifier.padding(horizontal = PageGutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectionContainer {
                        Text(
                            record.command,
                            Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(ControlShape).background(ShellColors.Ink)
                                .verticalScroll(rememberScrollState()).padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono),
                        )
                    }
                    Text("${record.hostLabel} · ${historyTime(record.at)} · ${record.source.label}",
                        color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = CardBorder)
                SheetRow(Icons.Rounded.ContentCopy, "Copy command") {
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("Command", record.command))
                    selected = null
                    scope.launch { snackbars.showSnackbar("Command copied.") }
                }
                SheetRow(Icons.Rounded.DataObject, "Save as snippet") {
                    selected = null
                    scope.launch {
                        runCatching {
                            val title = record.command.lineSequence().first().take(40).let { if (record.command.length > 40) "$it…" else it }
                            repo.saveSnippet(Snippet(UUID.randomUUID().toString(), title, record.command))
                        }.onSuccess { snackbars.showSnackbar("Saved to Snippets.") }
                            .onFailure { failed(it, "Could not save the snippet.") }
                    }
                }
                SheetRow(Icons.Rounded.DeleteOutline, "Delete from history", ShellColors.Danger) {
                    selected = null
                    scope.launch {
                        runCatching { repo.deleteCommand(record.id) }.onFailure { failed(it, "Could not delete the command.") }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(if (filterLabel != null) "Clear history for $filterLabel?" else "Clear all command history?") },
            text = { Text("This removes the saved commands from this device. Your shells' own history on the servers is not affected.") },
            confirmButton = {
                TextButton({
                    confirmClear = false
                    scope.launch {
                        runCatching { repo.clearHistory(hostFilter) }.onFailure { failed(it, "Could not clear history.") }
                    }
                }) { Text("Clear", color = ShellColors.Danger) }
            },
            dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun CommandRow(record: CommandRecord, showHost: Boolean, onClick: () -> Unit) {
    SurfaceCard(Modifier.clip(CardShape).clickable(onClickLabel = "Command options", onClick = onClick)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$", color = ShellColors.Online, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono))
                Text(record.command, Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val time = Instant.ofEpochMilli(record.at).atZone(ZoneId.systemDefault())
                val meta = listOfNotNull(record.hostLabel.takeIf { showHost }, "%02d:%02d".format(time.hour, time.minute))
                Text(meta.joinToString(" · "), Modifier.weight(1f, fill = false), color = ShellColors.TextLo,
                    style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (record.source != CommandSource.TYPED) SourceTag(record.source)
            }
        }
    }
}

@Composable
private fun SourceTag(source: CommandSource) {
    val tint = when (source) {
        CommandSource.AI -> ShellColors.Sky
        CommandSource.SNIPPET -> ShellColors.Lilac
        CommandSource.PASTE -> ShellColors.Amber
        CommandSource.STARTUP, CommandSource.HISTORY -> ShellColors.Accent
        CommandSource.TYPED -> ShellColors.TextLo
    }
    Text(source.label, color = tint, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.background(tint.copy(alpha = .14f), RoundedCornerShape6).padding(horizontal = 6.dp, vertical = 2.dp))
}

private val RoundedCornerShape6 = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)

@Composable
private fun SheetRow(icon: ImageVector, label: String, tint: Color = ShellColors.TextHi, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label, color = tint) },
        leadingContent = { Icon(icon, null, tint = if (tint == ShellColors.TextHi) ShellColors.TextLo else tint) },
        colors = ListItemDefaults.colors(containerColor = ShellColors.Surface),
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 4.dp),
    )
}

private fun countLabel(count: Int, noun: String) = "$count $noun" + if (count == 1) "" else "s"
