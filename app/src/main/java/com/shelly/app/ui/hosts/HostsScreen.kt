package com.shelly.app.ui.hosts

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shelly.app.data.Host
import com.shelly.app.di.ServiceLocator
import com.shelly.app.di.vmFactory
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HostsScreen(onConnect: (String) -> Unit, onEdit: (String?) -> Unit) {
    val repo = ServiceLocator.repo
    val vm: HostsViewModel = viewModel(factory = vmFactory { HostsViewModel(repo) })
    val all by repo.hosts.collectAsStateWithLifecycle()
    val groups by vm.grouped.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val recent = all.filter { it.lastConnected != null }.sortedByDescending { it.online }.take(6)
    var deleteHost by remember { mutableStateOf<Host?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            ScreenHeader("Hosts", "Manage your SSH connections") {
                if (all.isNotEmpty()) PrimaryAction("New host", Icons.Rounded.Add, { onEdit(null) })
            }
        }
        if (all.isEmpty()) {
            item {
                EmptyPanel(
                    Icons.Rounded.Dns, "Add your first host",
                    "Save an SSH server to open a terminal or browse its files.",
                    Modifier.padding(horizontal = PageGutter),
                ) {
                    Spacer(Modifier.height(18.dp))
                    PrimaryAction("New host", Icons.Rounded.Add, { onEdit(null) })
                }
            }
        } else {
            if (query.isBlank()) {
                item { ConnectionSummary(all.size, all.count { it.online }) }
            }
            item {
                OutlinedTextField(
                    value = query, onValueChange = vm::setQuery, singleLine = true,
                    placeholder = { Text("Search hosts, addresses or tags") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = ShellColors.TextLo) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton({ vm.setQuery("") }) { Icon(Icons.Rounded.Close, "Clear search") }
                    },
                    shape = ControlShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = ShellColors.Surface, focusedContainerColor = ShellColors.Surface,
                        unfocusedBorderColor = CardBorder,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(top = if (query.isBlank()) 16.dp else 0.dp),
                )
            }
            if (query.isBlank() && recent.isNotEmpty()) {
                item {
                    SectionLabel("QUICK CONNECT", Modifier.padding(horizontal = PageGutter))
                    LazyRow(contentPadding = PaddingValues(horizontal = PageGutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recent, key = { it.id }) { host ->
                            Surface(
                                onClick = { onConnect(host.id) }, shape = ControlShape,
                                color = ShellColors.Surface, border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
                            ) {
                                Row(
                                    Modifier.heightIn(min = 46.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    StatusDot(host.online)
                                    Text(host.label, Modifier.widthIn(max = 150.dp), style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
            groups.forEach { (group, hosts) ->
                stickyHeader {
                    Row(
                        Modifier.fillMaxWidth().background(ShellColors.Ink).padding(horizontal = PageGutter),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SectionLabel(group.uppercase(Locale.ROOT), Modifier.weight(1f, fill = false))
                        Text(hosts.size.toString(), Modifier.padding(top = 7.dp), color = ShellColors.TextLo,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono))
                    }
                }
                items(hosts, key = { it.id }) { host ->
                    HostCard(host, { onConnect(host.id) }, { onEdit(host.id) }, { deleteHost = host })
                }
            }
            if (groups.isEmpty() && query.isNotBlank()) item {
                EmptyPanel(Icons.Rounded.SearchOff, "No matching hosts", "Try a different name, address, or tag.",
                    Modifier.padding(horizontal = PageGutter, vertical = 18.dp))
            }
        }
    }
    deleteHost?.let { host ->
        AlertDialog(
            onDismissRequest = { deleteHost = null },
            title = { Text("Delete ${host.label}?") },
            confirmButton = { TextButton({
                deleteHost = null
                runCatching { vm.delete(host.id) }.onFailure { error = it.message ?: "Could not delete the host." }
            }) { Text("Delete", color = ShellColors.Danger) } },
            dismissButton = { TextButton({ deleteHost = null }) { Text("Cancel") } },
        )
    }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("Could not delete host") },
            text = { Text(message) }, confirmButton = { TextButton({ error = null }) { Text("OK") } })
    }
}

@Composable
private fun ConnectionSummary(saved: Int, connected: Int) {
    FeaturePanel(Modifier.padding(horizontal = PageGutter)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Metric(saved, "Saved hosts")
            Box(Modifier.width(1.dp).height(35.dp).background(CardBorder))
            Metric(connected, "Active sessions")
        }
    }
}

@Composable
private fun Metric(value: Int, label: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value.toString(), style = MaterialTheme.typography.headlineMedium.copy(fontFamily = Mono), color = ShellColors.Accent)
        Text(label, style = MaterialTheme.typography.labelMedium, color = ShellColors.TextLo)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HostCard(host: Host, onConnect: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    SurfaceCard(Modifier.padding(horizontal = PageGutter).padding(bottom = 8.dp).clip(CardShape).clickable(onClick = onConnect)) {
        Row(Modifier.padding(start = 13.dp, end = 4.dp, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OsAvatar(host.os)
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(host.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(host.endpoint, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), color = ShellColors.TextLo,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onConnect) {
                Icon(Icons.Rounded.Terminal, "Connect to ${host.label}", tint = ShellColors.Accent, modifier = Modifier.size(21.dp))
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Options for ${host.label}", tint = ShellColors.TextLo) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Edit") }, { menu = false; onEdit() }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                    DropdownMenuItem({ Text("Delete", color = ShellColors.Danger) }, { menu = false; onDelete() },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = ShellColors.Danger) })
                }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 13.dp), color = CardBorder)
        FlowRow(
            Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusDot(host.online)
                Text(
                    when {
                        host.online -> "Connected"
                        host.lastConnected != null -> "Last used ${host.lastConnected}"
                        else -> "Never connected"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (host.online) ShellColors.Online else ShellColors.TextLo,
                )
            }
            if (host.jumpHostId != null) Icon(Icons.AutoMirrored.Rounded.AltRoute, "Uses a jump host",
                tint = ShellColors.Amber, modifier = Modifier.size(16.dp))
            host.tags.take(3).forEach { TagChip(it) }
        }
    }
}

