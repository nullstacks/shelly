package com.shelly.app.ui.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
import kotlinx.coroutines.launch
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
                    Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WorkspaceBack(back)
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                }
                HorizontalDivider(color = CardBorder)
            }
            Column(
                Modifier.fillMaxWidth()
                    .weight(1f)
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

@Composable
internal fun Panel(
    title: String,
    detail: String = "",
    symbol: androidx.compose.ui.graphics.vector.ImageVector? = null,
    tone: androidx.compose.ui.graphics.Color = ShellColors.Accent,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    SurfaceCard {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (symbol != null) IconTile(symbol, tone)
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
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        content = body,
    )
}

@Composable
internal fun Ask(question: String, detail: String, close: () -> Unit, accept: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(question) },
        text = { Text(detail, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            Button({
                close()
                accept()
            }) {
                Text("Confirm")
            }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

@Composable
internal fun SaveSessions(tabs: List<TerminalTab>, hosts: List<Host>) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(tabs, tabs.map { it.title }, hosts) {
        if (tabs.isNotEmpty()) started = true
        if (started)
            runCatching {
                storage.note(
                    "sessions",
                    JSONArray()
                        .apply {
                            tabs.forEach { t ->
                                hosts
                                    .find { it.id == t.hostId }
                                    ?.let { h ->
                                        put(
                                            JSONObject()
                                                .put("id", h.id)
                                                .put("endpoint", h.endpoint)
                                                .put("title", t.title)
                                                .put("mux", t.mux.orEmpty())
                                        )
                                    }
                            }
                        }
                        .toString(),
                )
            }
    }
}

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
) {
    val scope = rememberCoroutineScope()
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
    Page("Sessions") {
        com.shelly.app.ui.sftp.QueueView()
        if (tabs.isEmpty() && saved.length() > 0)
            Panel(
                "Previous workspace",
                "Open fresh SSH shells or reattach tmux. Startup commands will be skipped.",
            ) {
                Actions {
                    Button({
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
                                        s.optString("mux").takeIf(muxName::matches),
                                        s.optString("title"),
                                        true,
                                    )
                                }
                        }
                        saved = JSONArray()
                    }) {
                        Text("Restore")
                    }
                    TextButton({
                        runCatching { storage.note("sessions", "") }
                            .onSuccess { saved = JSONArray() }
                            .onFailure { message = "Could not dismiss saved sessions." }
                    }) {
                        Text("Dismiss")
                    }
                }
            }
        if (hosts.none { !it.local })
            WorkspaceStart(
                Pose.Sessions,
                "Your first shell",
                "Add a host to open a terminal. Return here to switch shells and resume file edits.",
                "Add a host",
                newHost,
            )
        if (tabs.isNotEmpty())
            SectionLabel("Open shells · ${tabs.size}", topPadding = 0.dp, bottomPadding = 0.dp)
        for (t in tabs) {
            val h = hosts.find { it.id == t.hostId } ?: continue
            key(t) {
                val state by t.status.collectAsState()
                var rename by remember(t) { mutableStateOf(false) }
                Panel(
                    (h.label + " " + t.title).trim(), state.message + (t.mux?.let { " · tmux $it" } ?: ""),
                    ShellIcons.Terminal, if (state.connected) ShellColors.Online else ShellColors.Accent,
                ) {
                    val excerpt = if (showTerminalPreviews && foreground && state.connected) {
                        t.lastScreenPreview.collectAsStateWithLifecycle().value
                    } else ""
                    SessionStateTile(state, terminalScheme, preview = excerpt)
                    if (rename)
                        OutlinedTextField(
                            t.title,
                            { t.title = it.take(32) },
                            label = { Text("Tab name") },
                            singleLine = true,
                        )
                    var menu by remember(t) { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalButton({ open(t.id) }, Modifier.weight(1f)) {
                            ShellIcon(ShellIcons.Prompt, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (state.connected) "Resume" else "View shell")
                        }
                        IconButton({ showFile(t.hostId) }) {
                            ShellIcon(ShellIcons.FolderOpen, "Browse files", tint = ShellColors.Amber)
                        }
                        Box {
                            IconButton({ menu = true }) {
                                ShellIcon(ShellIcons.MoreVert, "Session options")
                            }
                            ShellMenu(menu, { menu = false }) {
                                ShellMenuItem(
                                    { Text("Duplicate") },
                                    {
                                        menu = false
                                        vm.create(h.id)
                                        vm.active.value?.let(open)
                                    },
                                )
                                ShellMenuItem(
                                    { Text(if (rename) "Done" else "Rename") },
                                    {
                                        menu = false
                                        rename = !rename
                                    },
                                )
                                ShellMenuItem(
                                    { Text("Move earlier") },
                                    {
                                        menu = false
                                        vm.move(t.id, -1)
                                    },
                                    enabled = t !== tabs.firstOrNull(),
                                )
                                ShellMenuItem(
                                    { Text("Move later") },
                                    {
                                        menu = false
                                        vm.move(t.id, 1)
                                    },
                                    enabled = t !== tabs.lastOrNull(),
                                )
                                ShellMenuItem(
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
            }
        }
        // Drafts change only when a file is edited, not when a session's status ticks, so read them once.
        val drafts = remember {
            runCatching { storage.extras().filter { it.startsWith("draft.") } }.getOrDefault(emptyList())
                .mapNotNull { key -> runCatching { JSONObject(storage.note(key)) }.getOrNull() }
        }
        for (d in drafts) {
            val h =
                hosts.find {
                    it.id == d.optString("host") && it.endpoint == d.optString("endpoint")
                } ?: continue
            TextButton({ recover(h.id, d.optString("folder"), d.optString("file")) }) {
                Text("Recover · " + h.label + " / " + d.optString("file"))
            }
        }
        for (file in files) {
            WorkspaceRow("Files · " + file.title, file.subtitle.ifEmpty { "Opening folder" }, ShellIcons.FolderOpen,
                tint = ShellColors.Amber) { showFileTab(file.id) }
        }
        var filter by remember { mutableStateOf("") }
        if (hosts.isNotEmpty())
            SectionLabel("Start a shell", topPadding = 6.dp, bottomPadding = 0.dp)
        if (hosts.size > 4)
            OutlinedTextField(
                filter,
                { filter = it },
                Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { ShellIcon(ShellIcons.Search, null) },
                placeholder = { Text("Find a host") },
            )
        for (h in
            hosts.filter {
                it.label.contains(filter, true) || it.endpoint.contains(filter, true)
            }) key(h.id) {
            var mux by remember { mutableStateOf(false) }
            var name by remember { mutableStateOf("") }
            var list by remember { mutableStateOf("") }
            var kill by remember { mutableStateOf(false) }
            Panel(h.label, h.endpoint, if (h.local) ShellIcons.Terminal else ShellIcons.Dns,
                if (h.local) ShellColors.Online else ShellColors.Sky) {
                Actions {
                    FilledTonalButton({
                        vm.create(h.id)
                        vm.active.value?.let(open)
                    }) {
                        ShellIcon(ShellIcons.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New shell")
                    }
                    if (!h.local && LocalWorkspace.current.shows(Feature.Tmux)) TextButton({
                        mux = !mux
                        if (mux)
                            scope.launch {
                                list =
                                    runCatching {
                                            device
                                                .execute(
                                                    h.id,
                                                    "command -v tmux >/dev/null && { tmux list-sessions -F '#{session_name}' 2>/dev/null || echo 'No sessions'; } || echo 'tmux unavailable'",
                                                )
                                                .output
                                        }
                                        .getOrElse { "Could not check tmux" }
                            }
                    }) {
                        Text("tmux")
                    }
                }
                if (mux) {
                    Text(list)
                    OutlinedTextField(
                        name,
                        { name = it },
                        label = { Text("Existing or new session") },
                        singleLine = true,
                    )
                    Actions {
                        Button(
                            {
                                vm.create(h.id, name, name)
                                vm.active.value?.let(open)
                            },
                            enabled = muxName.matches(name),
                        ) {
                            Text("Create or attach")
                        }
                        TextButton({ kill = true }, enabled = muxName.matches(name)) {
                            Text("Terminate")
                        }
                    }
                    Text(
                        "Detach with Ctrl+B then D. Resume automatically on reconnect.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (kill)
                        Ask("End tmux session?", h.label + " · " + name, { kill = false }) {
                            val target = name
                            scope.launch {
                                list =
                                    runCatching {
                                            device
                                                .execute(
                                                    h.id,
                                                    "tmux kill-session -t " + quote("=" + target),
                                                )
                                                .output
                                                .ifEmpty { "Ended $target" }
                                        }
                                        .getOrElse { "Unable to end session" }
                            }
                        }
                }
            }
        }
        ListGroup(title = "Terminal preferences") {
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
        }
    }
    close?.let { t ->
        Ask("Disconnect shell?", "Unsaved shell work may stop.", { close = null }) {
            vm.close(t.id)
        }
    }
}
