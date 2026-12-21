package com.shelly.app.ui.connections

import com.shelly.app.ui.design.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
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
    onRecent: (() -> Unit)? = null,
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

    fun LazyGridScope.hostRows(title: String, rows: List<Host>, activity: (() -> Unit)? = null) {
        if (rows.isEmpty()) return
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (activity == null) {
                    SectionLabel(title, Modifier.weight(1f), topPadding = 10.dp, bottomPadding = 0.dp)
                } else {
                    SectionLabel(title, Modifier.weight(1f), topPadding = 0.dp, bottomPadding = 4.dp)
                    ShellyTextButton(activity) { Text("Recent activity") }
                }
            }
        }
        items(rows, key = { "host-${it.id}" }, contentType = { "host" }) { host ->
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
        val openFileIds = openFiles.keys.toList()
        val grid = rememberLazyGridState()
        val collapsed by remember { derivedStateOf { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > 24 } }
        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Adaptive(280.dp),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = LocalDockInset.current + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { ConnectionHeading(collapsed) { onConfigure(null) } }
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
                        if (workspace.shows(Feature.HomeFiles)) Shortcut("Files", ShellIcons.FolderOpen, ShellColors.Accent) { onFiles(null) }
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
                items(tabs, key = { "session-${it.id}" }, contentType = { "session" }) { tab ->
                    val status by tab.status.collectAsStateWithLifecycle()
                    byId[tab.hostId]?.let { host ->
                        val row=host.copy(id=tab.id,label=(host.label+" "+tab.title).trim())
                        SessionCard(row, status, terminalScheme, { onConnect(tab.id) }, { onFiles(tab.hostId) }, { closing = row })
                    }
                }
                if (openFiles.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionLabel("Open files", topPadding = 10.dp, bottomPadding = 0.dp)
                }
                items(openFileIds, key = { "files-$it" }, contentType = { "file" }) { id ->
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
                val activity = onRecent?.takeIf {
                    workspace.shows(Feature.RecentConnections) && hosts.any { it.lastConnectedAt > 0 || it.lastConnected != null }
                }
                hostRows(if (recent.all { it.lastConnected != null }) "Recent hosts" else "Saved hosts", recent, activity)
                if (recent.isEmpty() && activity != null) item(span = { GridItemSpan(maxLineSpan) }) {
                    ShellyTextButton(activity) { Text("Recent activity") }
                }
                if (available.size > pinned.size + recent.size) item(span = { GridItemSpan(maxLineSpan) }) {
                    ShellyTextButton(onClick = onHosts) { Text("View all hosts (${hosts.size})") }
                }
            }
        }
    }
    closing?.let { host ->
        ShellyConfirmation("Close ${host.label}?", "This will disconnect the shell. Running commands may stop.",
            { closing = null }, label = "Disconnect", presentation = Presentation.Disconnect) { onClose(host.id) }
    }
    error?.let { message ->
        ShellyAlert(onDismissRequest = { error = null }, text = { Text(message) },
            confirmButton = { ShellyTextButton({ error = null }) { Text("OK") } })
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
            IconTile(if (preview != null) ShellIcons.Description else ShellIcons.FolderOpen, ShellColors.Accent, 34.dp)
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
            ShellyIconButton({ if (dirty) confirm = true else close() }, enabled = !busy) {
                ShellIcon(ShellIcons.Close, "Close files for " + host.label)
            }
        }
    }
    if (confirm) ShellyAlert(presentation = Presentation.Destructive, onDismissRequest = { confirm = false },
        title = { Text("Discard unsaved edits?") },
        text = { Text("Closing Files will discard your changes to " + preview?.file?.name + ".") },
        confirmButton = { ShellyTextButton(close, enabled = !busy) { Text("Discard", color = ShellColors.Danger) } },
        dismissButton = { ShellyTextButton({ confirm = false }) { Text("Keep open") } })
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
    return hosts.filter { it.matchesHost(query) }
}

@Composable
private fun ConnectionHeading(collapsed: Boolean, onNew: () -> Unit) {
    val inset by animateDpAsState(if (collapsed) 4.dp else 18.dp, label = "Title inset")
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, top = inset, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BrandMark(size = 32.dp)
        Text("Shelly", Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        GlassSurface {
            ShellyIconButton(onNew, Modifier.size(48.dp)) {
                ShellIcon(ShellIcons.Add, "New host", Modifier.size(26.dp), tint = ShellColors.Accent)
            }
        }
    }
}

@Composable
private fun RowScope.Shortcut(label: String, icon: ImageVector, color: Color, action: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier.weight(1f).pressFeedback(interaction).clip(CardShape)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = action).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconTile(icon, color, 48.dp)
        Text(label, style = MaterialTheme.typography.labelLarge, color = ShellColors.TextHi,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
private fun ConnectionRow(host: Host, onOpen: () -> Unit, onFiles: () -> Unit, onEdit: () -> Unit, onPin: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val pin by rememberUpdatedState(onPin)
    val files by rememberUpdatedState(onFiles)
    val swipe = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
        when (value) {
            SwipeToDismissBoxValue.StartToEnd -> pin()
            SwipeToDismissBoxValue.EndToStart -> files()
            SwipeToDismissBoxValue.Settled -> Unit
        }
        false
    })
    SwipeToDismissBox(swipe, modifier = Modifier.clip(CardShape), backgroundContent = {
        val start = swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd
        Box(Modifier.fillMaxSize().background(ShellColors.AccentSurface).padding(horizontal = 20.dp),
            contentAlignment = if (start) Alignment.CenterStart else Alignment.CenterEnd) {
            ShellIcon(when {
                !start -> ShellIcons.FolderOpen
                host.favorite -> ShellIcons.Unpin
                else -> ShellIcons.PushPin
            }, null, tint = ShellColors.Accent)
        }
    }) {
        Row(
            Modifier.fillMaxWidth().clip(CardShape).background(ShellColors.Surface)
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true }, onLongClickLabel = "Host options")
                .heightIn(min = 72.dp).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OsAvatar(host.displayOs, 44.dp, host.online)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(host.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(host.endpoint, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                    color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (host.lastConnectedAt > 0 && LocalWorkspace.current.shows(Feature.RecentConnections)) {
                    Text(historyTime(host.lastConnectedAt), style = MaterialTheme.typography.labelSmall, color = ShellColors.TextLo)
                }
                com.shelly.app.ui.navigation.lastHealth[host.id]?.let {
                    Text(it,style=MaterialTheme.typography.labelSmall,color=ShellColors.Online)
                }
            }
            ShellyIconButton(onFiles) { ShellIcon(ShellIcons.FolderOpen, "Files on ${host.label}", tint = ShellColors.TextLo) }
            Box {
                ShellyIconButton({ menu = true }) { ShellIcon(ShellIcons.MoreVert, "Options for ${host.label}", tint = ShellColors.TextLo) }
                ShellyMenu(menu, { menu = false }) {
                    ShellyMenuItem({ Text("Browse files") }, { menu = false; onFiles() },
                        leadingIcon = { ShellIcon(ShellIcons.FolderOpen, null) })
                    ShellyMenuItem({ Text(if (host.favorite) "Unpin" else "Pin to Connections") }, { menu = false; onPin() },
                        leadingIcon = { ShellIcon(if (host.favorite) ShellIcons.Unpin else ShellIcons.PushPin, null) })
                    ShellyMenuItem({ Text("Edit host") }, { menu = false; onEdit() },
                        leadingIcon = { ShellIcon(ShellIcons.Edit, null) })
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
                OsAvatar(host.displayOs, 40.dp)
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
            ShellyIconButton(onFiles) { ShellIcon(ShellIcons.FolderOpen, "Browse files on ${host.label}", tint = ShellColors.TextLo) }
            ShellyIconButton(onClose) { ShellIcon(ShellIcons.Close, "Close session for ${host.label}", tint = ShellColors.TextLo) }
        }
    }
}
@Composable
private fun LocalLinuxCard(host: Host, onOpen: () -> Unit, onFiles: () -> Unit) {
    Surface(onOpen, Modifier.fillMaxWidth(), shape = CardShape, color = ShellColors.Surface,
        border = BorderStroke(1.dp, CardBorder)) {
        Row(Modifier.heightIn(min = 72.dp).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OsAvatar(host.displayOs, 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(host.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Local shell · no server needed", color = ShellColors.TextLo,
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TagChip("Local")
            ShellyIconButton(onFiles) { ShellIcon(ShellIcons.FolderOpen, "Files on ${host.label}", tint = ShellColors.TextLo) }
        }
    }
}

@Composable
private fun GetStarted(onNewHost: () -> Unit) {
    WorkspaceStart(Pose.Home, "Add your first host",
        "Enter an SSH address above or save a server with a password or key.",
        "Add a host", onNewHost)
}
