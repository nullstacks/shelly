package com.shelly.app.ui.connections

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import android.os.SystemClock
import kotlinx.coroutines.delay
import com.shelly.app.R
import com.shelly.app.data.Host
import com.shelly.app.data.SshTarget
import com.shelly.app.data.parseSshTarget
import com.shelly.app.ui.components.*
import com.shelly.app.ui.terminal.TerminalStatus
import com.shelly.app.ui.terminal.TerminalViewModel
import com.shelly.app.ui.theme.*

@OptIn(ExperimentalLayoutApi::class)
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
    var submitted by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val query = input.trim()
    val target = remember(query) { parseSshTarget(query) }
    val sshCommand = query.startsWith("ssh", ignoreCase = true) && query.getOrNull(3)?.isWhitespace() == true
    val endpointInput = sshCommand ||
        query.startsWith("ssh://", ignoreCase = true) || '@' in query || ':' in query
    val matches = remember(hosts, query, target, endpointInput) {
        if (query.isEmpty()) return@remember emptyList()
        val exact = hosts.filter { it.label.equals(query, ignoreCase = true) }
        when {
            exact.isNotEmpty() -> exact
            endpointInput && target != null -> hosts.filter(target::matches)
            else -> hosts.filter {
                it.label.contains(query, true) || it.address.contains(query, true) || it.endpoint.contains(query, true)
            }
        }
    }
    val pinned = remember(hosts) { hosts.filter(Host::favorite).sortedBy { it.label.lowercase() } }
    // Pinned hosts already have their own section, so recents skip them.
    val recent = remember(hosts) {
        hosts.filter { it.lastConnected != null && !it.favorite }.sortedByDescending(Host::lastConnectedAt).take(5)
    }
    val invalidTarget = submitted && matches.isEmpty() && target == null
    val hint = when {
        invalidTarget -> "Enter user@host, host:port, or ssh user@host -p 22."
        submitted && matches.size > 1 -> "Choose a saved host from the results."
        query.isEmpty() -> "For example, ssh user@host -p 22"
        else -> null
    }

    fun updateInput(value: String) {
        input = value
        submitted = false
    }

    fun connect() {
        focus.clearFocus()
        submitted = true
        when {
            matches.size == 1 -> onConnect(matches.first().id)
            matches.isEmpty() && target != null -> onConfigure(target)
        }
    }

    ConstrainedContent(Modifier.statusBarsPadding().imePadding()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 280.dp),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                WorkspaceTitle("Connections", mark = true, horizontalPadding = 0.dp)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SurfaceCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Quick connect", style = MaterialTheme.typography.titleMedium)
                        ShellTextField(
                            input, ::updateInput, "Search or enter user@host",
                            leadingIcon = ImageVector.vectorResource(R.drawable.ic_nav_connections),
                            trailingIcon = {
                                if (input.isNotEmpty()) IconButton({ updateInput("") }) {
                                    Icon(Icons.Rounded.Close, "Clear connection input")
                                }
                            },
                            isError = invalidTarget,
                            supportingText = hint,
                            monospace = true,
                            keyboardOptions = KeyboardOptions(
                                autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Go,
                            ),
                            keyboardActions = KeyboardActions(onGo = { if (query.isNotEmpty()) connect() }),
                        )
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            OutlinedButton(onClick = { onConfigure(null) }, shape = ControlShape) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("New host")
                            }
                            val action = if (target != null && matches.isEmpty()) "Set up host" else "Connect"
                            PrimaryAction(action, Icons.Rounded.Link, ::connect, enabled = query.isNotEmpty())
                        }
                    }
                }
            }

            if (matches.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Saved matches", bottomPadding = 0.dp) }
                items(matches, key = { "match-${it.id}" }) { host ->
                    ConnectionRow(host) { onConnect(host.id) }
                }
            }
            if (tabs.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Open sessions", bottomPadding = 0.dp) }
            items(tabs, key = { "session-${it.id}" }) { tab ->
                val status by tab.status.collectAsStateWithLifecycle()
                val host = hostsById[tab.id]
                if (host != null) SessionCard(host, status, { onConnect(tab.id) }, { terminal.close(tab.id) })
            }

            if (query.isEmpty()) {
                if (hosts.isEmpty() && tabs.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { GetStarted { onConfigure(null) } }
                }
                if (pinned.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Pinned", bottomPadding = 0.dp) }
                items(pinned, key = { "pinned-${it.id}" }) { host ->
                    ConnectionRow(host) { onConnect(host.id) }
                }
                if (recent.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Recent hosts", bottomPadding = 0.dp) }
                items(recent, key = { "recent-${it.id}" }) { host ->
                    ConnectionRow(host) { onConnect(host.id) }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Connection tools", bottomPadding = 0.dp) }
                item {
                    WorkspaceRow("SFTP file browser", "Browse, upload, and download files", Icons.Rounded.FolderOpen,
                        tint = ShellColors.Amber, onClick = onFiles)
                }
                if (hosts.isNotEmpty()) item {
                    WorkspaceRow("Saved hosts", "Browse your server list", Icons.Rounded.Dns,
                        onClick = onHosts)
                }
            }
        }
    }
}

@Composable
private fun ConnectionRow(host: Host, onOpen: () -> Unit) {
    Surface(
        onOpen, Modifier.fillMaxWidth(), shape = CardShape, color = ShellColors.Surface,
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
        onOpen, Modifier.fillMaxWidth(), shape = CardShape,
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
                    val now by produceState(SystemClock.elapsedRealtime(), status.connectedAt) {
                        while (status.connectedAt > 0) {
                            delay(15_000)
                            value = SystemClock.elapsedRealtime()
                        }
                    }
                    Text(when {
                        status.connected -> "Connected · ${uptime(now - status.connectedAt)}"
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

private fun uptime(millis: Long): String {
    val minutes = (millis / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min"
        minutes < 24 * 60 -> "${minutes / 60} h ${minutes % 60} min"
        else -> "${minutes / (24 * 60)} d ${minutes / 60 % 24} h"
    }
}

/** First-run guide shown until the first host is saved. */
@Composable
private fun GetStarted(onNewHost: () -> Unit) {
    SurfaceCard(Modifier.padding(top = 4.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Get started", style = MaterialTheme.typography.titleMedium)
                Text("Three steps to your first shell.", color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
            }
            GetStartedStep(1, "Add a host", "Enter its address and sign in with a password or an SSH key.")
            GetStartedStep(2, "Verify the server", "Compare the fingerprint with one from your server administrator.")
            GetStartedStep(3, "Work your way", "Open terminal tabs, run saved snippets, or transfer files over SFTP.")
            PrimaryAction("Add your first host", Icons.Rounded.Add, onNewHost)
        }
    }
}

@Composable
private fun GetStartedStep(number: Int, title: String, detail: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(28.dp).background(ShellColors.AccentSurface, androidx.compose.foundation.shape.CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(number.toString(), color = ShellColors.Accent, style = MaterialTheme.typography.labelLarge.copy(fontFamily = Mono))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
        }
    }
}
