package com.shelly.app.ui.connections

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.Feature
import com.shelly.app.data.Host
import com.shelly.app.data.SshTarget
import com.shelly.app.data.parseSshTarget
import com.shelly.app.ui.components.*
import com.shelly.app.ui.sftp.SftpViewModel
import com.shelly.app.ui.terminal.TerminalStatus
import com.shelly.app.ui.terminal.TerminalTab
import com.shelly.app.ui.theme.*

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
    terminalScheme: String = "Midnight",
    onResumeFiles: (String) -> Unit = { host -> onFiles(host) },
    localLinux: Host? = null,
) {
    var input by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var closing by remember { mutableStateOf<Host?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val query = input.trim()
    val target = remember(query) { parseSshTarget(query) }
    val matches = remember(hosts, query) { matchingHosts(hosts, query, target) }
    val byId = remember(hosts, localLinux) { (hosts + listOfNotNull(localLinux)).associateBy(Host::id) }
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

    val workspace = LocalWorkspace.current
    val showShortcuts = listOf(Feature.HomeHosts, Feature.HomeFiles, Feature.HomeSnippets, Feature.HomeHistory)
        .any(workspace::shows)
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
                    WorkspaceRow("Set up host", target.displayName(), ShellIcons.Add, onClick = { configureTarget(target) })
                }
            } else {
                if (showShortcuts) item(span = { GridItemSpan(maxLineSpan) }) {
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 2 else 4,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (workspace.shows(Feature.HomeHosts)) Shortcut("Hosts", ShellIcons.Dns, ShellColors.Sky, onHosts)
                        if (workspace.shows(Feature.HomeFiles)) Shortcut("Files", ShellIcons.FolderOpen, ShellColors.Amber) { onFiles(null) }
                        if (workspace.shows(Feature.HomeSnippets)) Shortcut("Snippets", ShellIcons.DataObject, ShellColors.Lilac, onSnippets)
                        if (workspace.shows(Feature.HomeHistory)) Shortcut("History", ShellIcons.History, ShellColors.Online, onHistory)
                    }
                }
                if (localLinux != null && tabs.none { it.hostId == localLinux.id }) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SectionLabel("This device", topPadding = 10.dp, bottomPadding = 0.dp)
                    }
                    item(key = "local-linux") {
                        LocalLinuxCard(localLinux, { openMatch(localLinux.id) }) { onFiles(localLinux.id) }
                    }
                }
                if (tabs.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionLabel("Open sessions", topPadding = 10.dp, bottomPadding = 0.dp)
                }
                items(tabs, key = { "session-${it.id}" }) { tab ->
                    val status by tab.status.collectAsStateWithLifecycle()
                    byId[tab.hostId]?.let { host ->
                        val row=host.copy(id=tab.id,label=(host.label+" "+tab.title).trim())
                        SessionCard(row, status, terminalScheme, { onConnect(tab.id) }, { onFiles(tab.hostId) }, { closing = row })
                    }
                }
                if (openFiles.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionLabel("Open files", topPadding = 10.dp, bottomPadding = 0.dp)
                }
                items(openFiles.keys.toList(), key = { "files-$it" }) { id ->
                    val browser = openFiles[id]
                    val host = browser?.hostId?.let(byId::get)
                    if (browser != null && host != null) {
                        FileSessionCard(host, browser, { onResumeFiles(id) }, { onCloseFiles(id) })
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
        Row(Modifier.heightIn(min = 56.dp).padding(start = 10.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconTile(if (preview != null) ShellIcons.Description else ShellIcons.FolderOpen, ShellColors.Amber, 34.dp)
            Column(Modifier.weight(1f)) {
                Text(preview?.file?.name ?: host.label, style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(when {
                    preview?.saving == true -> "Saving…"
                    dirty -> host.label + " · Unsaved edits"
                    preview != null -> host.label + " · " + state.path
                    else -> state.operation ?: state.path.ifEmpty { "Open folder" }
                }.let { "SFTP · " + it }, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (dirty) ShellColors.Amber else ShellColors.TextLo)
            }
            IconButton({ if (dirty) confirm = true else close() }, enabled = !busy) {
                Icon(ShellIcons.Close, "Close files for " + host.label)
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
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 4.dp, top = 20.dp, bottom = 8.dp)) {
        val compact = maxWidth < 302.dp * LocalDensity.current.fontScale
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandMark(size = 34.dp)
            Spacer(Modifier.width(12.dp))
            Text("Shelly", Modifier.weight(1f).semantics { heading() },
                style = if (compact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge)
            // Secondary weight: the empty state and quick connect own the primary action.
            if (compact) {
                FilledTonalIconButton(onNew) { Icon(ShellIcons.Add, "New host") }
            } else {
                FilledTonalButton(onNew, shape = CircleShape, contentPadding = ActionPadding) {
                    Icon(ShellIcons.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("New host")
                }
            }
        }
    }
}

@Composable
private fun RowScope.Shortcut(label: String, icon: ImageVector, color: Color, action: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier.weight(1f).pressFeedback(interaction).clip(CardShape)
            .background(ShellColors.Surface).border(1.dp, CardBorder, CardShape)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = action).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconTile(icon, color, 40.dp)
        Text(label, style = MaterialTheme.typography.labelLarge, color = ShellColors.TextHi,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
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
            Modifier.heightIn(min = 76.dp).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OsAvatar(host.os, 44.dp, host.online)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(host.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(host.endpoint, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                    color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis)
                com.shelly.app.ui.navigation.lastHealth[host.id]?.let {
                    Text(it,style=MaterialTheme.typography.labelSmall,color=ShellColors.Online)
                }
            }
            IconButton(onFiles) { Icon(ShellIcons.FolderOpen, "Files on ${host.label}", tint = ShellColors.TextLo) }
            Box {
                IconButton({ menu = true }) { Icon(ShellIcons.MoreVert, "Options for ${host.label}", tint = ShellColors.TextLo) }
                ShellMenu(menu, { menu = false }) {
                    ShellMenuItem({ Text("Browse files") }, { menu = false; onFiles() },
                        leadingIcon = { Icon(ShellIcons.FolderOpen, null) })
                    ShellMenuItem({ Text(if (host.favorite) "Unpin" else "Pin to Connections") }, { menu = false; onPin() },
                        leadingIcon = { Icon(if (host.favorite) ShellIcons.Unpin else ShellIcons.PushPin, null) })
                    ShellMenuItem({ Text("Edit host") }, { menu = false; onEdit() },
                        leadingIcon = { Icon(ShellIcons.Edit, null) })
                }
            }
        }
    }
}

@Composable
private fun SessionCard(host: Host, status: TerminalStatus, scheme: String, onOpen: () -> Unit, onFiles: () -> Unit, onClose: () -> Unit) {
    // One row, one surface: the state reads from the tinted icon and the status line, not a nested box.
    val tint = when {
        status.connected -> ShellColors.Online
        status.connecting -> ShellColors.Amber
        else -> ShellColors.Offline
    }
    val state = when {
        status.connected -> "Connected"
        status.connecting -> "Connecting…"
        else -> "Disconnected"
    }
    Surface(onOpen, Modifier.fillMaxWidth(), shape = CardShape, color = ShellColors.Surface,
        border = BorderStroke(1.dp, if (status.connected) tint.copy(alpha = .35f) else CardBorder)) {
        Row(Modifier.heightIn(min = 72.dp).padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box {
                IconTile(ShellIcons.Terminal, if (status.connected) tint else ShellColors.Accent, 40.dp)
                if (status.connected) StatusBadge(Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(host.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = ShellColors.TextHi, style = MaterialTheme.typography.titleMedium)
                Text(host.endpoint, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ShellColors.TextLo,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono))
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TagChip(if (host.local) "Local" else "SSH")
                    Text(state, color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
            IconButton(onFiles) { Icon(ShellIcons.FolderOpen, "Browse files on ${host.label}", tint = ShellColors.TextLo) }
            IconButton(onClose) { Icon(ShellIcons.Close, "Close session for ${host.label}", tint = ShellColors.TextLo) }
        }
    }
}
@Composable
private fun LocalLinuxCard(host: Host, onOpen: () -> Unit, onFiles: () -> Unit) {
    Surface(onOpen, Modifier.fillMaxWidth(), shape = CardShape, color = ShellColors.Surface,
        border = BorderStroke(1.dp, CardBorder)) {
        Row(Modifier.heightIn(min = 72.dp).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(ShellIcons.Terminal, ShellColors.Online, 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(host.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Local shell · no server needed", color = ShellColors.TextLo,
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TagChip("Local")
            IconButton(onFiles) { Icon(ShellIcons.FolderOpen, "Files on ${host.label}", tint = ShellColors.TextLo) }
        }
    }
}

@Composable
private fun GetStarted(onNewHost: () -> Unit) {
    WorkspaceStart(ShellIcons.Dns, "Add your first host",
        "Enter an SSH address above or save a server with a password or key.",
        "Add a host", onNewHost)
}
