package com.shelly.app.ui.navigation

import com.shelly.app.ui.design.*

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.*
import com.shelly.app.ui.components.*
import com.shelly.app.ui.terminal.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun Page(
    title: String,
    back: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val inset = LocalDockInset.current
    ConstrainedContent(Modifier.statusBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            if (back != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = PageGutter - 2.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WorkspaceBack(back)
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.width(48.dp))
                }
            }
            Column(
                Modifier.fillMaxWidth()
                    .weight(1f)
                    .then(if (back != null) Modifier.fadeUnderBar() else Modifier)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PageGutter),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (back == null) WorkspaceTitle(title, mark = true, horizontalPadding = 0.dp)
                else Spacer(Modifier.height(4.dp))
                content()
                Spacer(Modifier.navigationBarsPadding().height(inset + 16.dp))
            }
        }
    }
}

/** [Page] for screens whose length depends on saved data. Only visible rows are composed. */
@Composable
internal fun LazyPage(title: String, action: (@Composable () -> Unit)? = null, content: LazyListScope.() -> Unit) {
    val inset = LocalDockInset.current
    ConstrainedContent(Modifier.statusBarsPadding().imePadding()) {
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = PageGutter),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "title") {
                if (action == null) WorkspaceTitle(title, mark = true, horizontalPadding = 0.dp)
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { WorkspaceTitle(title, mark = true, horizontalPadding = 0.dp) }
                    Box(Modifier.padding(top = 12.dp)) { action() }
                }
            }
            content()
            item(key = "end") { Spacer(Modifier.navigationBarsPadding().height(inset + 16.dp)) }
        }
    }
}

@Composable
internal fun Panel(
    title: String,
    detail: String = "",
    symbol: androidx.compose.ui.graphics.vector.ImageVector? = null,
    tone: androidx.compose.ui.graphics.Color = ShellColors.Accent,
    system: OsType? = null,
    file: RemoteFile? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    SurfaceCard {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = CardInset, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (system != null) {
                ShellyHostRow(title, detail, avatar = { OsAvatar(system, CardIcon) })
            } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    file != null -> FileIcon(file)
                    symbol != null -> IconTile(symbol, tone)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    if (detail.isNotBlank()) Text(
                        detail,
                        color = ShellColors.TextLo,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            content()
        }
    }
}

@Composable
internal fun Actions(body: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(ListGap),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        content = body,
    )
}

@Composable
internal fun SaveSessions(
    tabs: List<TerminalTab>, hosts: List<Host>,
    save: (String) -> Unit = { storage.note("sessions", it) },
) {
    val currentTabs by rememberUpdatedState(tabs)
    val currentHosts by rememberUpdatedState(hosts)
    LaunchedEffect(Unit) {
        // Encrypting and committing can take several frames. One collector keeps the writes in order.
        snapshotFlow { if (currentTabs.isEmpty()) null else sessionList(currentTabs, currentHosts) }
            .dropWhile { it == null }.map { it ?: "[]" }.distinctUntilChanged().conflate()
            .collect { list -> withContext(Dispatchers.IO) { runCatching { save(list) } } }
    }
}

private fun sessionList(tabs: List<TerminalTab>, hosts: List<Host>): String = JSONArray().apply {
    for (tab in tabs) {
        val host = hosts.find { it.id == tab.hostId } ?: continue
        put(JSONObject().put("id", host.id).put("endpoint", host.endpoint)
            .put("title", tab.title).put("mux", tab.mux.orEmpty()))
    }
}.toString()

@Composable
internal fun Sessions(
    vm: TerminalViewModel,
    hosts: List<Host>,
    tabs: List<TerminalTab>,
    files: List<com.shelly.app.ui.terminal.WorkspaceDockItem>,
    recover: (String, String, String) -> Unit,
    open: (String) -> Unit,
    showFile: (String) -> Unit,
    newHost: () -> Unit,
    customizeKeys:()->Unit,
    terminalScheme: String = "Midnight",
    showTerminalPreviews: Boolean = true,
    onPreviewProtection: (Boolean) -> Unit = {},
    showFileTab: (String) -> Unit = showFile,
    segments: (@Composable () -> Unit)? = null,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val foreground = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    DisposableEffect(showTerminalPreviews, tabs.isNotEmpty()) {
        onPreviewProtection(showTerminalPreviews && tabs.isNotEmpty())
        onDispose { onPreviewProtection(false) }
    }
    var message by remember { mutableStateOf("") }
    var retry by remember {
        mutableStateOf(runCatching { storage.note("retry") != "off" }.getOrDefault(false))
    }
    var close by remember { mutableStateOf<TerminalTab?>(null) }
    var saved by remember {
        mutableStateOf(
            runCatching { JSONArray(storage.note("sessions")) }.getOrDefault(JSONArray())
        )
    }
    // Drafts change only when a file is edited, not when a session's status ticks, so read them once.
    val drafts = remember {
        runCatching { storage.extras().filter { it.startsWith("draft.") } }.getOrDefault(emptyList())
            .mapNotNull { key -> runCatching { JSONObject(storage.note(key)) }.getOrNull() }
    }
    var filter by remember { mutableStateOf("") }
    val visible = remember(hosts, filter) {
        val term = if (hosts.size > 4) filter.trim() else ""
        hosts.filter { it.matchesHost(term) }
    }
    val openShells = remember(tabs, hosts) {
        val byId = hosts.associateBy { it.id }
        tabs.mapNotNull { tab -> byId[tab.hostId]?.let { tab to it } }
    }
    LazyPage("Sessions") {
        if (segments != null) item(key = "segments") { segments() }
        if (com.shelly.app.ui.sftp.Transfers.items.isNotEmpty())
            item(key = "transfers") { com.shelly.app.ui.sftp.QueueView() }
        if (tabs.isEmpty() && saved.length() > 0) item(key = "restore") {
            Panel(
                "Previous workspace",
                "Open fresh SSH shells or reattach tmux. Startup commands will be skipped.",
            ) {
                Actions {
                    ShellyButton({
                        for (i in 0 until saved.length()) {
                            val s = saved.optJSONObject(i) ?: continue
                            hosts
                                .find {
                                    it.id == s.optString("id") &&
                                        it.endpoint == s.optString("endpoint")
                                }
                                ?.let {
                                    vm.create(
                                        it.id,
                                        s.optString("mux").takeIf(::validMux),
                                        s.optString("title"),
                                        true,
                                    )
                                }
                        }
                        saved = JSONArray()
                    }) {
                        Text("Restore")
                    }
                    ShellyTextButton({
                        runCatching { storage.note("sessions", "") }
                            .onSuccess { saved = JSONArray() }
                            .onFailure { message = "Could not dismiss saved sessions." }
                    }) {
                        Text("Dismiss")
                    }
                }
            }
        }
        if (hosts.none { !it.local }) item(key = "welcome") {
            WorkspaceStart(
                Pose.Sessions,
                "Your first shell",
                "Add a host to open a terminal. Return here to switch shells and resume file edits.",
                "Add a host",
                newHost,
            )
        }
        if (tabs.isNotEmpty()) item(key = "shells") {
            SectionLabel("Open shells · ${tabs.size}", topPadding = 0.dp, bottomPadding = 0.dp)
        }
        items(openShells, key = { (tab) -> "shell-" + tab.id }, contentType = { "shell" }) { (t, h) ->
            // A reconnected shell keeps its row but starts with fresh state.
            Box(Modifier.animateItem()) { key(t) {
                val state by t.status.collectAsState()
                var rename by remember(t) { mutableStateOf(false) }
                Panel(
                    (h.label + " " + t.title).trim(), state.message + (t.mux?.let { " · " + com.shelly.app.data.muxLabel(it) } ?: ""),
                    system = h.displayOs,
                ) {
                    val excerpt = if (showTerminalPreviews && foreground && state.connected) {
                        t.lastScreenPreview.collectAsStateWithLifecycle().value
                    } else ""
                    SessionStateTile(state, terminalScheme, preview = excerpt)
                    if (rename)
                        ShellyField(
                            t.title,
                            { t.title = it.take(32) },
                            label = { Text("Tab name") },
                            singleLine = true,
                        )
                    var menu by remember(t) { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ShellyButton({ open(t.id) }, Modifier.weight(1f)) {
                            ShellIcon(ShellIcons.Prompt, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (state.connected) "Resume" else "View shell")
                        }
                        ShellyIconButton({ showFile(t.hostId) }) {
                            ShellIcon(ShellIcons.FolderOpen, "Browse files", tint = ShellColors.Amber)
                        }
                        Box {
                            ShellyIconButton({ menu = true }) {
                                ShellIcon(ShellIcons.MoreVert, "Session options")
                            }
                            ShellyMenu(menu, { menu = false }) {
                                ShellyMenuItem(
                                    { Text("Duplicate") },
                                    {
                                        menu = false
                                        vm.create(h.id)
                                        vm.active.value?.let(open)
                                    },
                                )
                                ShellyMenuItem(
                                    { Text(if (rename) "Done" else "Rename") },
                                    {
                                        menu = false
                                        rename = !rename
                                    },
                                )
                                ShellyMenuItem(
                                    { Text("Move earlier") },
                                    {
                                        menu = false
                                        vm.move(t.id, -1)
                                    },
                                    enabled = t !== tabs.firstOrNull(),
                                )
                                ShellyMenuItem(
                                    { Text("Move later") },
                                    {
                                        menu = false
                                        vm.move(t.id, 1)
                                    },
                                    enabled = t !== tabs.lastOrNull(),
                                )
                                ShellyMenuItem(
                                    { Text("Close session", color = ShellColors.Danger) },
                                    {
                                        menu = false
                                        close = t
                                    },
                                )
                            }
                        }
                    }
                }
            } }
        }
        for (d in drafts) {
            val h =
                hosts.find {
                    it.id == d.optString("host") && it.endpoint == d.optString("endpoint")
                } ?: continue
            item { ShellyTextButton({ recover(h.id, d.optString("folder"), d.optString("file")) }) {
                Text("Recover · " + h.label + " / " + d.optString("file"))
            } }
        }
        items(files, key = { "file-" + it.id }, contentType = { "file" }) { file ->
            WorkspaceRow("Files · " + file.title, file.subtitle.ifEmpty { "Opening folder" }, ShellIcons.FolderOpen,
                tint = ShellColors.Amber) { showFileTab(file.id) }
        }
        if (hosts.isNotEmpty()) item(key = "start") {
            SectionLabel("Start a shell", topPadding = 6.dp, bottomPadding = 0.dp)
        }
        if (hosts.size > 4) item(key = "search") {
            ShellySearchBar(filter, { filter = it }, "Find a host", Modifier.fillMaxWidth(), compact = true)
        }
        items(visible, key = { "host-" + it.id }, contentType = { "host" }) { h ->
            Panel(h.label, h.endpoint, system = h.displayOs) {
                ShellActions(
                    host = h,
                    allowTmux = !h.local && LocalWorkspace.current.shows(Feature.Tmux),
                    execute = { device.execute(h.id, it) },
                    open = { name ->
                        if (name == null) vm.create(h.id) else vm.create(h.id, name, name)
                        vm.active.value?.let(open)
                    },
                )
            }
        }
        item(key = "preferences") { ShellySection(title = "Terminal preferences") {
            SwitchRow(
                "Auto reconnect", "Reopen dropped shells when the network returns", retry,
                { on ->
                    runCatching { storage.note("retry", if (on) "on" else "off") }
                        .onSuccess { retry = on }
                        .onFailure { message = "Could not save your preference." }
                },
                icon = ShellIcons.Refresh,
            )
            GroupDivider()
            GroupRow("Customize shortcut keys", "Reorder the terminal bar or add your own", ShellIcons.Keyboard,
                tint = ShellColors.Sky, onClick = customizeKeys)
            if (message.isNotBlank()) Text(message, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
                color = ShellColors.Danger)
        } }
    }
    close?.let { t ->
        ShellyConfirmation("Disconnect shell?", "Unsaved shell work may stop.", { close = null },
            label = "Disconnect", presentation = Presentation.Disconnect) { vm.close(t.id) }
    }
}
