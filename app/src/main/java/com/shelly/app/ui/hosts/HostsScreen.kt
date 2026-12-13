package com.shelly.app.ui.hosts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shelly.app.data.Host
import com.shelly.app.di.ServiceLocator
import com.shelly.app.di.vmFactory
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

private const val DefaultGroup = "Ungrouped"

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HostsScreen(onConnect: (String) -> Unit, onFiles: (String) -> Unit, onEdit: (String?) -> Unit, onHistory: (String) -> Unit, onBack: () -> Unit) {
    val repo = ServiceLocator.repo
    val vm: HostsViewModel = viewModel(factory = vmFactory { HostsViewModel(repo) })
    val all by repo.hosts.collectAsStateWithLifecycle()
    val groups by vm.grouped.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    var search by rememberSaveable { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var recentFirst by rememberSaveable { mutableStateOf(false) }
    var deleteHost by remember { mutableStateOf<Host?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    // A single default group is just noise; only label groups when there is something to tell apart.
    val showGroupHeaders = groups.size > 1 || groups.keys.firstOrNull() != DefaultGroup

    val requestFocus = remember { FocusRequester() }
    fun closeSearch() {
        search = false
        vm.setQuery("")
    }
    BackHandler(search) { closeSearch() }
    LaunchedEffect(search) { if (search) requestFocus.requestFocus() }

    ScreenScaffold(
        title = "Hosts",
        compact = true,
        navigationIcon = { WorkspaceBack { if (search) closeSearch() else onBack() } },
        titleContent = if (search) {
            { SearchField(query, vm::setQuery, "Name, group or tag", Modifier.focusRequester(requestFocus), compact = true) }
        } else null,
        actions = {
            if (!search && all.isNotEmpty()) IconButton({ search = true }) {
                Icon(Icons.Rounded.Search, "Search hosts")
            }
            Box {
                IconButton({ sortMenu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort hosts") }
                DropdownMenu(sortMenu, { sortMenu = false }) {
                    DropdownMenuItem({ Text("Name") }, { recentFirst = false; sortMenu = false },
                        trailingIcon = { if (!recentFirst) Icon(Icons.Rounded.Check, "Selected") })
                    DropdownMenuItem({ Text("Last connected") }, { recentFirst = true; sortMenu = false },
                        trailingIcon = { if (recentFirst) Icon(Icons.Rounded.Check, "Selected") })
                }
            }
        },
        floatingActionButton = {
            if (all.isNotEmpty()) ShellFab("New host", Icons.Rounded.Add, { onEdit(null) }, expanded = fabExpanded)
        },
    ) {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = LocalDockInset.current + 96.dp)) {
            if (all.isEmpty()) {
                item {
                    EmptyState(
                        Icons.Rounded.Dns, "Add your first host",
                        "Save an SSH server to open a terminal or browse its files.",
                        Modifier.padding(top = 32.dp),
                    ) {
                        Spacer(Modifier.height(24.dp))
                        PrimaryAction("New host", Icons.Rounded.Add, { onEdit(null) })
                    }
                }
            } else {
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(horizontal = PageGutter, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HostFilter.entries.forEach { option ->
                            FilterChip(filter == option, { vm.filter.value = option },
                                { Text("${option.label}  ${all.count(option.matches)}") },
                                shape = androidx.compose.foundation.shape.CircleShape)
                        }
                    }
                }
                groups.forEach { (group, hosts) ->
                    if (showGroupHeaders) {
                        stickyHeader {
                            Row(
                                Modifier.fillMaxWidth().background(ShellColors.Ink).padding(horizontal = PageGutter, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    group, Modifier.weight(1f, fill = false), color = ShellColors.TextLo,
                                    style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Text(hosts.size.toString(), color = ShellColors.Offline, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    } else {
                        item { Spacer(Modifier.height(8.dp)) }
                    }
                    val order = if (recentFirst) compareByDescending(Host::lastConnectedAt) else compareBy<Host> { it.label.lowercase() }
                    val sorted = hosts.sortedWith(compareByDescending<Host> { it.favorite }.then(order))
                    items(sorted, key = { it.id }) { host ->
                        HostCard(
                            host, { onConnect(host.id) }, { onEdit(host.id) }, onDelete = { deleteHost = host },
                            onHistory = { onHistory(host.id) }, onFiles = { onFiles(host.id) },
                            onFavorite = {
                                runCatching { vm.setFavorite(host.id, !host.favorite) }
                                    .onFailure { error = it.message ?: "Could not update the host." }
                            },
                            onDuplicate = {
                                runCatching { vm.duplicate(host.id) }
                                    .onSuccess(onEdit)
                                    .onFailure { error = it.message ?: "Could not duplicate the host." }
                            },
                        )
                    }
                }
                if (groups.isEmpty() && (query.isNotBlank() || filter != HostFilter.All)) {
                    item {
                        EmptyState(Icons.Rounded.SearchOff, "No matching hosts", "Try a different search or filter.") {
                            TextButton({ closeSearch(); vm.filter.value = HostFilter.All }) { Text("Show all hosts") }
                        }
                    }
                }
            }
        }
    }

    deleteHost?.let { host ->
        AlertDialog(
            onDismissRequest = { deleteHost = null },
            title = { Text("Delete ${host.label}?") },
            text = { Text("This removes the saved host from Shelly.") },
            confirmButton = { TextButton({
                deleteHost = null
                runCatching { vm.delete(host.id) }.onFailure { error = it.message ?: "Could not delete the host." }
            }) { Text("Delete", color = ShellColors.Danger) } },
            dismissButton = { TextButton({ deleteHost = null }) { Text("Cancel") } },
        )
    }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("Something went wrong") },
            text = { Text(message) }, confirmButton = { TextButton({ error = null }) { Text("OK") } })
    }
}

@Composable
private fun HostCard(
    host: Host,
    onConnect: () -> Unit,
    onEdit: () -> Unit,
    onFiles: () -> Unit,
    onDelete: () -> Unit,
    onFavorite: () -> Unit,
    onDuplicate: () -> Unit,
    onHistory: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    SurfaceCard(
        Modifier.padding(horizontal = PageGutter, vertical = 4.dp).clip(CardShape)
            .clickable(onClickLabel = "Connect to ${host.label}", onClick = onConnect),
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OsAvatar(host.os, online = host.online)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(host.label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (host.favorite) Icon(Icons.Rounded.PushPin, "Pinned", Modifier.size(15.dp), tint = ShellColors.Amber)
                }
                Text(host.endpoint, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), color = ShellColors.TextLo,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                HostMeta(host)
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Options for ${host.label}", tint = ShellColors.TextLo) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Connect") }, { menu = false; onConnect() }, leadingIcon = { Icon(Icons.Rounded.Terminal, null) })
                    DropdownMenuItem({ Text("Browse files") }, { menu = false; onFiles() },
                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) })
                    DropdownMenuItem({ Text(if (host.favorite) "Unpin" else "Pin to Connections") }, { menu = false; onFavorite() },
                        leadingIcon = { Icon(if (host.favorite) Icons.Rounded.PushPin else Icons.Outlined.PushPin, null,
                            tint = if (host.favorite) ShellColors.Amber else LocalContentColor.current) })
                    DropdownMenuItem({ Text("Command history") }, { menu = false; onHistory() },
                        leadingIcon = { Icon(Icons.Rounded.History, null) })
                    HorizontalDivider(color = CardBorder)
                    DropdownMenuItem({ Text("Edit") }, { menu = false; onEdit() }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                    DropdownMenuItem({ Text("Duplicate") }, { menu = false; onDuplicate() }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) })
                    DropdownMenuItem({ Text("Delete", color = ShellColors.Danger) }, { menu = false; onDelete() },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = ShellColors.Danger) })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HostMeta(host: Host) {
    FlowRow(
        Modifier.padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Padded to the chip height so status text and tag text share a baseline.
        Row(
            Modifier.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                when {
                    host.online -> "Connected"
                    host.lastConnected != null -> "Last used ${host.lastConnected}"
                    else -> "Never connected"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (host.online) ShellColors.Online else ShellColors.TextLo,
            )
            if (host.jumpHostId != null) Icon(Icons.AutoMirrored.Rounded.AltRoute, "Uses a jump host",
                Modifier.size(16.dp), tint = ShellColors.Amber)
        }
        host.tags.take(3).forEach { TagChip(it) }
    }
}
