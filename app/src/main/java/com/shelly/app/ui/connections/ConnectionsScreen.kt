package com.shelly.app.ui.connections

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.R
import com.shelly.app.data.Host
import com.shelly.app.data.SshTarget
import com.shelly.app.data.parseSshTarget
import com.shelly.app.ui.components.*
import com.shelly.app.ui.sftp.SftpViewModel
import com.shelly.app.ui.terminal.TerminalStatus
import com.shelly.app.ui.terminal.TerminalTab
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun ConnectionsScreen(
    hosts: List<Host>,
    tabs: List<TerminalTab>,
    onConnect: (String) -> Unit,
    onClose: (String) -> Unit,
    onConfigure: (SshTarget?) -> Unit,
    onFiles: (String?) -> Unit,
    onHosts: () -> Unit,
    onSnippets: () -> Unit,
    onHistory: () -> Unit,
    onEdit: (String) -> Unit,
    onFavorite: (String, Boolean) -> Unit,
    openFiles: Map<String, SftpViewModel> = emptyMap(),
    onCloseFiles: (String) -> Unit = {},
) {
    var input by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var closing by remember { mutableStateOf<Host?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val query = input.trim()
    val target = remember(query) { parseSshTarget(query) }
    val matches = remember(hosts, query) { matchingHosts(hosts, query, target) }
    val byId = remember(hosts) { hosts.associateBy(Host::id) }
    val available = remember(hosts, tabs) {
        val open = tabs.mapTo(hashSetOf()) { it.hostId }
        hosts.filterNot { it.id in open }
    }
    val pinned = remember(available) { available.filter(Host::favorite).sortedBy { it.label.lowercase() } }
    val recent = remember(available) {
        available.filterNot(Host::favorite).sortedWith(
            compareByDescending(Host::lastConnectedAt).thenBy { it.label.lowercase() },
        ).take(5)
    }

    fun updateInput(value: String) {
        input = value
        submitted = false
    }

    // Return to the session list when leaving a search for a shell or host setup.
    fun openMatch(id: String) {
        updateInput("")
        focus.clearFocus()
        onConnect(id)
    }

    fun configureTarget(target: SshTarget) {
        updateInput("")
        focus.clearFocus()
        onConfigure(target)
    }

    fun connect() {
        focus.clearFocus()
        submitted = true
        when {
            matches.size == 1 -> openMatch(matches.first().id)
            matches.isEmpty() && target != null -> configureTarget(target)
        }
    }

    BackHandler(input.isNotEmpty()) { updateInput(""); focus.clearFocus() }

    fun LazyGridScope.hostRows(title: String, rows: List<Host>) {
        if (rows.isEmpty()) return
        item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel(title, topPadding = 10.dp, bottomPadding = 0.dp) }
        items(rows, key = { "host-${it.id}" }) { host ->
            ConnectionRow(host, { openMatch(host.id) }, { onFiles(host.id) }, { onEdit(host.id) }) {
                runCatching { onFavorite(host.id, !host.favorite) }
                    .onFailure { error = it.message ?: "Could not update the host." }
            }
        }
    }

    ConstrainedContent(Modifier.statusBarsPadding().imePadding()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(280.dp),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = LocalDockInset.current + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { ConnectionHeading { onConfigure(null) } }
            item(span = { GridItemSpan(maxLineSpan) }) {
                QuickConnect(
                    input, ::updateInput,
                    action = if (matches.isEmpty() && target != null) "Set up host" else "Connect",
                    error = when {
                        !submitted -> null
                        matches.isEmpty() && target == null -> "Enter user@host, host:port or ssh user@host -p 22."
                        matches.size > 1 -> "Choose a saved host below."
                        else -> null
                    },
                    connect = ::connect,
                )
            }
            if (query.isNotEmpty()) {
                hostRows("Saved matches", matches)
                if (matches.isEmpty() && target != null) item(span = { GridItemSpan(maxLineSpan) }) {
                    WorkspaceRow("Set up host", target.displayName(), Icons.Rounded.Add, onClick = { configureTarget(target) })
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Shortcut("Hosts", Icons.Rounded.Dns, ShellColors.Sky, onHosts)
                        Shortcut("Files", Icons.Rounded.FolderOpen, ShellColors.Amber) { onFiles(null) }
                        Shortcut("Snippets", Icons.Rounded.DataObject, ShellColors.Lilac, onSnippets)
                        Shortcut("History", Icons.Rounded.History, ShellColors.Online, onHistory)
                    }
                }
                for(h in hosts){
                    val health=com.shelly.app.ui.navigation.lastHealth[h.id]
                    if(health!=null)item{Text(h.label+" · Last sample · "+health,style=MaterialTheme.typography.bodySmall)}
                }
                if (tabs.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionLabel("Open sessions", topPadding = 10.dp, bottomPadding = 0.dp)
                }
                items(tabs, key = { "session-${it.id}" }) { tab ->
                    val status by tab.status.collectAsStateWithLifecycle()
                    byId[tab.hostId]?.let { host ->
                        val row=host.copy(id=tab.id,label=(host.label+" "+tab.title).trim())
                        SessionCard(row, status, { onConnect(tab.id) }, { onFiles(tab.hostId) }, { closing = row })
                    }
                }
                if (openFiles.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionLabel("Open files", topPadding = 10.dp, bottomPadding = 0.dp)
                }
                items(openFiles.keys.toList(), key = { "files-$it" }) { id ->
                    val browser = openFiles[id]
                    val host = byId[id]
                    if (browser != null && host != null) {
                        FileSessionCard(host, browser, { onFiles(id) }, { onCloseFiles(id) })
                    }
                }
                if (hosts.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    GetStarted { onConfigure(null) }
                }
                hostRows("Pinned", pinned)
                hostRows(if (recent.all { it.lastConnected != null }) "Recent hosts" else "Saved hosts", recent)
                if (available.size > pinned.size + recent.size) item(span = { GridItemSpan(maxLineSpan) }) {
                    TextButton(onClick = onHosts) { Text("View all hosts (${hosts.size})") }
                }
            }
        }
    }
    closing?.let { host ->
        AlertDialog(
            onDismissRequest = { closing = null },
            title = { Text("Close ${host.label}?") },
            text = { Text("This will disconnect the shell. Running commands may stop.") },
            confirmButton = { TextButton({ closing = null; onClose(host.id) }) { Text("Disconnect", color = ShellColors.Danger) } },
            dismissButton = { TextButton({ closing = null }) { Text("Cancel") } },
        )
    }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, text = { Text(message) },
            confirmButton = { TextButton({ error = null }) { Text("OK") } })
    }
}

@Composable
private fun FileSessionCard(host: Host, browser: SftpViewModel, resume: () -> Unit, close: () -> Unit) {
    val state by browser.state.collectAsStateWithLifecycle()
    val preview by browser.preview.collectAsStateWithLifecycle()
    val draft = preview?.position?.draft
    val dirty = draft != null && draft.text != (preview?.content as? com.shelly.app.ui.sftp.PreviewContent.Text)?.source
    val busy = preview?.saving == true || state.operation != null
    var confirm by remember { mutableStateOf(false) }
    Surface(resume, Modifier.fillMaxWidth(), shape = CardShape, color = ShellColors.Surface,
        border = BorderStroke(1.dp, CardBorder)) {
        Row(Modifier.heightIn(min = 68.dp).padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconTile(if (preview != null) Icons.Rounded.Description else Icons.Rounded.FolderOpen, ShellColors.Amber, 38.dp)
            Column(Modifier.weight(1f)) {
                Text(preview?.file?.name ?: host.label, style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(when {
                    preview?.saving == true -> "Saving…"
                    dirty -> host.label + " · Unsaved edits"
                    preview != null -> host.label + " · " + state.path
                    else -> state.operation ?: state.path.ifEmpty { "Open folder" }
                }, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (dirty) ShellColors.Amber else ShellColors.TextLo)
            }
            IconButton({ if (dirty) confirm = true else close() }, enabled = !busy) {
                Icon(Icons.Rounded.Close, "Close files for " + host.label)
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Discard unsaved edits?") },
        text = { Text("Closing Files will discard your changes to " + preview?.file?.name + ".") },
        confirmButton = { TextButton(close, enabled = !busy) { Text("Discard", color = ShellColors.Danger) } },
        dismissButton = { TextButton({ confirm = false }) { Text("Keep open") } })
}

private fun SshTarget.displayName() = buildString {
    if (username != null) append("$username@")
    append(if (':' in address) "[$address]" else address)
    append(":$port")
}

internal fun matchingHosts(hosts: List<Host>, query: String, target: SshTarget?): List<Host> {
    if (query.isEmpty()) return emptyList()
    val exact = hosts.filter { it.label.equals(query, ignoreCase = true) }
    if (exact.isNotEmpty()) return exact
    if ('@' in query || ':' in query || query.startsWith("ssh ", true)) {
        return if (target != null) hosts.filter(target::matches) else emptyList()
    }
    return hosts.filter { it.label.contains(query, true) || it.address.contains(query, true) || it.endpoint.contains(query, true) }
}

@Composable
private fun ConnectionHeading(onNew: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp)) {
        val compact = maxWidth < 330.dp * LocalDensity.current.fontScale
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Connections", Modifier.weight(1f).semantics { heading() },
                style = if (compact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge)
            if (compact) {
                FilledIconButton(onNew) { Icon(Icons.Rounded.Add, "New host") }
            } else {
                PrimaryAction("New host", Icons.Rounded.Add, onNew)
            }
        }
    }
}

@Composable
private fun RowScope.Shortcut(label: String, icon: ImageVector, color: Color, action: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier.weight(1f).pressFeedback(interaction).clip(ControlShape)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = action).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(46.dp).background(color.copy(alpha = .13f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(23.dp), tint = color)
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = ShellColors.TextHi)
    }
}

@Composable
private fun ConnectionRow(host: Host, onOpen: () -> Unit, onFiles: () -> Unit, onEdit: () -> Unit, onPin: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Surface(
        onOpen, Modifier.fillMaxWidth(), shape = CardShape, color = ShellColors.Surface,
        border = BorderStroke(1.dp, CardBorder),
    ) {
        Row(
            Modifier.heightIn(min = 72.dp).padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OsAvatar(host.os, 42.dp, host.online)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(host.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(host.endpoint, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                    color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Options for ${host.label}", tint = ShellColors.TextLo) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Browse files") }, { menu = false; onFiles() },
                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) })
                    DropdownMenuItem({ Text(if (host.favorite) "Unpin" else "Pin to Connections") }, { menu = false; onPin() },
                        leadingIcon = { Icon(if (host.favorite) Icons.Rounded.PushPin else Icons.Outlined.PushPin, null) })
                    DropdownMenuItem({ Text("Edit host") }, { menu = false; onEdit() },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                }
            }
        }
    }
}

@Composable
private fun SessionCard(host: Host, status: TerminalStatus, onOpen: () -> Unit, onFiles: () -> Unit, onClose: () -> Unit) {
    Surface(
        onOpen, Modifier.fillMaxWidth(), shape = CardShape,
        color = ShellColors.Surface, border = BorderStroke(1.dp, CardBorder),
    ) {
        Row(
            Modifier.padding(start = 13.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(ImageVector.vectorResource(R.drawable.ic_nav_connections), ShellColors.Accent, 40.dp)
            Spacer(Modifier.width(12.dp))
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
            IconButton(onFiles) { Icon(Icons.Rounded.FolderOpen, "Browse files on ${host.label}", tint = ShellColors.TextLo) }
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

@Composable
private fun GetStarted(onNewHost: () -> Unit) {
    Column {
        SectionLabel("Get started", topPadding = 10.dp, bottomPadding = 12.dp)
        SurfaceCard {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Step(Icons.Rounded.Dns, "Add your first host", "Save a server address and sign in with a password or SSH key.")
                Step(Icons.Rounded.Fingerprint, "Verify the server", "Check the fingerprint with your administrator before trusting it.")
                Step(Icons.Rounded.Terminal, "Open a shell", "Run commands, switch tabs or browse files over SFTP.")
                PrimaryAction("Add a host", Icons.Rounded.Add, onNewHost)
            }
        }
    }
}

@Composable
private fun Step(icon: ImageVector, title: String, detail: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, Modifier.padding(top = 2.dp).size(22.dp), tint = ShellColors.Accent)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
