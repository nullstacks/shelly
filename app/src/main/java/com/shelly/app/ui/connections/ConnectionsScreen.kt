package com.shelly.app.ui.connections

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.R
import com.shelly.app.data.Host
import com.shelly.app.data.SshTarget
import com.shelly.app.data.parseSshTarget
import com.shelly.app.ui.components.*
import com.shelly.app.ui.terminal.TerminalStatus
import com.shelly.app.ui.terminal.TerminalViewModel
import com.shelly.app.ui.theme.*

@Composable
fun ConnectionsScreen(
    hosts: List<Host>,
    terminal: TerminalViewModel,
    onConnect: (String) -> Unit,
    onConfigure: (SshTarget?) -> Unit,
    onFiles: () -> Unit,
    onHosts: () -> Unit,
) {
    val tabs by terminal.tabs.collectAsStateWithLifecycle()
    val hostsById = remember(hosts) { hosts.associateBy(Host::id) }
    var input by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val query = input.trim()
    val matches = remember(hosts, query) {
        if (query.isEmpty()) emptyList() else hosts.filter {
            it.label.contains(query, true) || it.address.contains(query, true) || it.endpoint.contains(query, true)
        }
    }
    val recent = remember(hosts) {
        hosts.filter { it.lastConnected != null }.sortedByDescending(Host::lastConnectedAt).take(5)
    }

    fun connect() {
        focus.clearFocus()
        val exact = hosts.filter { it.label.equals(query, true) }
        val target = parseSshTarget(query)
        val endpointInput = query.startsWith("ssh ", ignoreCase = true) || query.startsWith("ssh://") ||
            '@' in query || ':' in query
        val matching = when {
            exact.isNotEmpty() -> exact
            !endpointInput && matches.isNotEmpty() -> matches
            target != null -> hosts.filter(target::matches)
            else -> matches
        }
        when {
            matching.size == 1 -> onConnect(matching.first().id)
            matching.size > 1 -> message = "Choose a saved host from the results."
            target != null -> onConfigure(target)
            else -> message = "Enter user@host, host:port, or ssh user@host -p 22."
        }
    }

    ConstrainedContent(Modifier.statusBarsPadding().imePadding()) {
        LazyColumn(contentPadding = PaddingValues(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            item {
                WorkspaceTitle("Connections", mark = true)
                SurfaceCard(Modifier.padding(horizontal = PageGutter)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Quick connect", style = MaterialTheme.typography.titleMedium)
                        ShellTextField(
                            input, { input = it; message = null }, "Search or enter user@host",
                            leadingIcon = ImageVector.vectorResource(R.drawable.ic_nav_connections),
                            trailingIcon = {
                                if (input.isNotEmpty()) IconButton({ input = ""; message = null }) {
                                    Icon(Icons.Rounded.Close, "Clear connection input")
                                }
                            },
                            isError = message != null,
                            supportingText = message,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { if (query.isNotEmpty()) connect() }),
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            PrimaryAction("Connect", Icons.Rounded.Link, { connect() }, enabled = query.isNotEmpty())
                        }
                    }
                }
            }

            if (matches.isNotEmpty()) {
                item { SectionLabel("Saved matches", Modifier.padding(horizontal = PageGutter), bottomPadding = 0.dp) }
                items(matches, key = { "match-${it.id}" }) { host ->
                    ConnectionRow(host, Modifier.padding(horizontal = PageGutter)) { onConnect(host.id) }
                }
            }
            if (tabs.isNotEmpty()) item { SectionLabel("Open sessions", Modifier.padding(horizontal = PageGutter)) }
            items(tabs, key = { "session-${it.id}" }) { tab ->
                val status by tab.status.collectAsStateWithLifecycle()
                val host = hostsById[tab.id]
                if (host != null) SessionCard(host, status, { onConnect(tab.id) }, { terminal.close(tab.id) })
            }

            if (query.isEmpty()) {
                if (recent.isNotEmpty()) item { SectionLabel("Recent hosts", Modifier.padding(horizontal = PageGutter)) }
                items(recent, key = { "recent-${it.id}" }) { host ->
                    ConnectionRow(host, Modifier.padding(horizontal = PageGutter)) { onConnect(host.id) }
                }
                item { SectionLabel("Connection tools", Modifier.padding(horizontal = PageGutter)) }
                item {
                    WorkspaceRow("New SSH host", "Save a server and its sign-in details", Icons.Rounded.Add,
                        Modifier.padding(horizontal = PageGutter)) { onConfigure(null) }
                }
                item {
                    WorkspaceRow("SFTP file browser", "Browse, upload, and download files", Icons.Rounded.FolderOpen,
                        Modifier.padding(horizontal = PageGutter), ShellColors.Amber, onFiles)
                }
                if (hosts.isNotEmpty()) item {
                    WorkspaceRow("Saved hosts", "Browse your server list", Icons.Rounded.Dns,
                        Modifier.padding(horizontal = PageGutter), onClick = onHosts)
                }
            }
        }
    }
}

@Composable
private fun ConnectionRow(host: Host, modifier: Modifier, onOpen: () -> Unit) {
    Surface(
        onOpen, modifier.fillMaxWidth(), shape = CardShape, color = ShellColors.Surface,
        border = BorderStroke(1.dp, CardBorder),
    ) {
        Row(
            Modifier.heightIn(min = 65.dp).padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OsAvatar(host.os, 38.dp, host.online)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(host.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(host.endpoint, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                    color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = ShellColors.TextLo)
        }
    }
}

@Composable
private fun SessionCard(host: Host, status: TerminalStatus, onOpen: () -> Unit, onClose: () -> Unit) {
    Surface(
        onOpen, Modifier.padding(horizontal = PageGutter).fillMaxWidth(), shape = CardShape,
        color = ShellColors.Surface, border = BorderStroke(1.dp, CardBorder),
    ) {
        Row(
            Modifier.padding(start = 13.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            IconTile(ImageVector.vectorResource(R.drawable.ic_nav_connections), ShellColors.Accent, 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(host.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Text(host.endpoint, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ShellColors.TextLo,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusDot(status.connected)
                    Text(when {
                        status.connected -> "Connected"
                        status.connecting -> "Connecting"
                        else -> "Disconnected"
                    }, color = if (status.connected) ShellColors.Online else ShellColors.TextLo,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
            IconButton(onClose) { Icon(Icons.Rounded.Close, "Close session for ${host.label}") }
        }
    }
}
