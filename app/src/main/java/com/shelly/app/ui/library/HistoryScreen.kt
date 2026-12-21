package com.shelly.app.ui.library

import com.shelly.app.ui.design.*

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
import java.time.format.DateTimeFormatter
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
    var source by rememberSaveable { mutableStateOf<CommandSource?>(null) }
    var sourceMenu by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var hostMenu by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<CommandRecord?>(null) }
    var pendingDelete by remember { mutableStateOf<Set<String>?>(null) }
    // Hosts that appear in history, including ones since deleted, so old entries stay filterable.
    val historyHosts = remember(history, hosts) {
        val byId = hosts.associateBy { it.id }
        history.distinctBy { it.hostId }.map { record ->
            byId[record.hostId]?.let(::HostChoice) ?: HostChoice(record.hostId, record.hostLabel, null)
        }
    }
    val filterLabel = hostFilter?.let { id ->
        historyHosts.firstOrNull { it.id == id }?.label ?: hosts.firstOrNull { it.id == id }?.label
    }
    if (hostMenu) ShellySheet({ hostMenu = false }) {
        HostChoiceList(historyHosts, hostFilter, { hostMenu = false }, "Filter by host",
            "All hosts", { hostFilter = null; hostMenu = false }) {
            hostFilter = it.id
            hostMenu = false
        }
    }
    val shown = remember(history, hostFilter, query, source, hosts) {
        val term = query.trim()
        val matchingHosts = hosts.filter { it.matchesHost(term) }.mapTo(hashSetOf()) { it.id }
        history.filter {
            (hostFilter == null || it.hostId == hostFilter) && (source == null || it.source == source) &&
                (term.isEmpty() || it.command.contains(term, true) || it.hostLabel.contains(term, true) || it.hostId in matchingHosts)
        }
    }
    val days = remember(shown) {
        val zone = ZoneId.systemDefault()
        shown.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }.values.toList()
    }

    fun copyCommand(record: CommandRecord) {
        val clip = ClipData.newPlainText("Command", record.command)
        clip.description.extras = android.os.PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        if (android.os.Build.VERSION.SDK_INT < 33) scope.launch { snackbars.showSnackbar("Command copied.") }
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
            if (shown.isNotEmpty()) {
                ShellyIconButton({ pendingDelete = shown.mapTo(hashSetOf()) { it.id } }) {
                    ShellIcon(ShellIcons.DeleteSweep, "Clear displayed commands")
                }
            }
        },
        snackbarHost = { ShellySnackbarHost(snackbars) },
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
                        ShellIcon(ShellIcons.PauseCircle, null, tint = ShellColors.Amber)
                        Text("Recording is off. New commands are not saved.", Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium)
                        ShellyTextButton(onSettings) { Text("Settings") }
                    }
                }
            }
            if (history.isNotEmpty()) item {
                ShellySearchBar(query, { query = it }, "Search commands or hosts", Modifier.fillMaxWidth(), compact = true)
            }
            if (history.isNotEmpty()) item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        ShellyFilter(
                            selected = hostFilter != null,
                            onClick = { hostMenu = true },
                            label = { Text(filterLabel ?: "All hosts", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { ShellIcon(ShellIcons.compact(ShellIcons.Dns), null, Modifier.size(18.dp)) },
                            trailingIcon = { ShellIcon(ShellIcons.compact(ShellIcons.ArrowDropDown), null, Modifier.size(18.dp)) },
                            shape = ControlShape,
                        )
                    }
                    Box {
                        ShellyFilter(
                            selected = source != null, onClick = { sourceMenu = true },
                            label = { Text(source?.label ?: "All sources") },
                            leadingIcon = { ShellIcon(ShellIcons.Tune, null, Modifier.size(18.dp)) },
                            trailingIcon = { ShellIcon(ShellIcons.ArrowDropDown, null, Modifier.size(18.dp)) },
                            shape = ControlShape,
                        )
                        ShellyMenu(sourceMenu, { sourceMenu = false }) {
                            for (choice in listOf(null) + CommandSource.entries) {
                                ShellyMenuItem(
                                    text = { Text(choice?.label ?: "All sources") },
                                    trailingIcon = { if (source == choice) ShellIcon(ShellIcons.Check, "Selected") },
                                    onClick = { source = choice; sourceMenu = false },
                                )
                            }
                        }
                    }
                    Text(countLabel(shown.size, "command"), Modifier.align(Alignment.CenterVertically),
                        color = ShellColors.TextLo, style = MaterialTheme.typography.labelLarge)
                }
            }
            when {
                history.isEmpty() -> item {
                    WorkspaceEmpty(Pose.Commands, "No commands yet",
                        "Commands you run in a terminal appear here. Start a command with a space to keep it out of history.",
                        Modifier.padding(top = 48.dp))
                }
                shown.isEmpty() -> item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        WorkspaceEmpty(ShellIcons.SearchOff, "No matching commands", "Try another host, source or search.")
                        ShellyTextButton({ query = ""; source = null; hostFilter = null }) { Text("Reset filters") }
                    }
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
                items(records, key = CommandRecord::id, contentType = { "command" }) { record ->
                    CommandRow(record, filterLabel == null, { copyCommand(record) }) { selected = record }
                }
            }
        }
    }

    selected?.let { record ->
        ShellySheet({ selected = null }, containerColor = ShellColors.Surface) {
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
                SheetRow(ShellIcons.ContentCopy, "Copy command") {
                    copyCommand(record)
                    selected = null
                }
                SheetRow(ShellIcons.DataObject, "Save as snippet") {
                    selected = null
                    scope.launch {
                        runCatching {
                            val title = record.command.lineSequence().first().take(40).let { if (record.command.length > 40) "$it…" else it }
                            repo.saveSnippet(Snippet(UUID.randomUUID().toString(), title, record.command))
                        }.onSuccess { snackbars.showSnackbar("Saved to Snippets.") }
                            .onFailure { failed(it, "Could not save the snippet.") }
                    }
                }
                SheetRow(ShellIcons.DeleteOutline, "Delete from history", ShellColors.Danger) {
                    selected = null
                    scope.launch {
                        runCatching { repo.deleteCommand(record.id) }.onFailure { failed(it, "Could not delete the command.") }
                    }
                }
            }
        }
    }

    pendingDelete?.let { ids ->
        ShellyAlert(presentation = Presentation.Destructive,
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${countLabel(ids.size, "command")}?") },
            text = { Text("Only the displayed commands will be removed from this device. Server history stays unchanged.") },
            confirmButton = {
                ShellyTextButton({
                    pendingDelete = null
                    scope.launch {
                        runCatching { repo.deleteCommands(ids) }.onFailure { failed(it, "Could not clear history.") }
                    }
                }) { Text("Clear", color = ShellColors.Danger) }
            },
            dismissButton = { ShellyTextButton({ pendingDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun CommandRow(record: CommandRecord, showHost: Boolean, copy: () -> Unit, onClick: () -> Unit) {
    SurfaceCard(Modifier.clip(CardShape).clickable(onClickLabel = "Command options", onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$", color = ShellColors.Online, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono))
                    Text(record.command, Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val time = Instant.ofEpochMilli(record.at).atZone(ZoneId.systemDefault())
                    val meta = listOfNotNull(record.hostLabel.takeIf { showHost }, time.format(historyClock))
                    Text(meta.joinToString(" · "), Modifier.weight(1f, fill = false), color = ShellColors.TextLo,
                        style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (record.source != CommandSource.TYPED) SourceTag(record.source)
                }
            }
            ShellyIconButton(copy) { ShellIcon(ShellIcons.ContentCopy, "Copy command", Modifier.size(20.dp)) }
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
        leadingContent = { ShellIcon(icon, null, tint = if (tint == ShellColors.TextHi) ShellColors.TextLo else tint) },
        colors = ListItemDefaults.colors(containerColor = ShellColors.Surface),
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 4.dp),
    )
}

private fun countLabel(count: Int, noun: String) = "$count $noun" + if (count == 1) "" else "s"

private val historyClock = DateTimeFormatter.ofPattern("HH:mm")
