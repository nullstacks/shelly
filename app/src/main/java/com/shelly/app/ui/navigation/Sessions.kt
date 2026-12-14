package com.shelly.app.ui.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    files: List<String>,
    recover: (String, String, String) -> Unit,
    open: (String) -> Unit,
    showFile: (String) -> Unit,
    newHost: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var retry by remember {
        mutableStateOf(runCatching { storage.note("retry") != "off" }.getOrDefault(false))
    }
    var keys by remember { mutableStateOf(runCatching { storage.note("keys") }.getOrDefault("")) }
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
        if (hosts.isEmpty())
            WorkspaceStart(
                ShellIcons.Terminal,
                "Your first shell",
                "Add a host to open a terminal. Return here to switch shells and resume file edits.",
                "Add a host",
                newHost,
            )
        if (tabs.isNotEmpty())
            SectionLabel("Open shells · ${tabs.size}", topPadding = 0.dp, bottomPadding = 0.dp)
        for (t in tabs) {
            val h = hosts.find { it.id == t.hostId } ?: continue
            val state by t.status.collectAsState()
            var rename by remember(t) { mutableStateOf(false) }
            Panel(
                (h.label + " " + t.title).trim(), state.message + (t.mux?.let { " · tmux $it" } ?: ""),
                ShellIcons.Terminal, if (state.connected) ShellColors.Online else ShellColors.Accent,
            ) {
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
                        Icon(ShellIcons.Prompt, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (state.connected) "Resume" else "View shell")
                    }
                    IconButton({ showFile(t.hostId) }) {
                        Icon(ShellIcons.FolderOpen, "Browse files", tint = ShellColors.Amber)
                    }
                    Box {
                        IconButton({ menu = true }) {
                            Icon(ShellIcons.MoreVert, "Session options")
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
        for (key in storage.extras().filter { it.startsWith("draft.") }) {
            val d = runCatching { JSONObject(storage.note(key)) }.getOrNull() ?: continue
            val h =
                hosts.find {
                    it.id == d.optString("host") && it.endpoint == d.optString("endpoint")
                } ?: continue
            TextButton({ recover(h.id, d.optString("folder"), d.optString("file")) }) {
                Text("Recover · " + h.label + " / " + d.optString("file"))
            }
        }
        for (id in files) {
            val host = hosts.find { it.id == id } ?: continue
            WorkspaceRow("Files · " + host.label, host.endpoint, ShellIcons.FolderOpen, tint = ShellColors.Amber) {
                showFile(id)
            }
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
                leadingIcon = { Icon(ShellIcons.Search, null) },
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
            Panel(h.label, h.endpoint, ShellIcons.Dns, ShellColors.Sky) {
                Actions {
                    FilledTonalButton({
                        vm.create(h.id)
                        vm.active.value?.let(open)
                    }) {
                        Icon(ShellIcons.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New shell")
                    }
                    if (LocalWorkspace.current.shows(Feature.Tmux)) TextButton({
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
        Panel("Terminal preferences", symbol = ShellIcons.Tune) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Auto reconnect",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Switch(
                    retry,
                    { on ->
                        runCatching { storage.note("retry", if (on) "on" else "off") }
                            .onSuccess { retry = on }
                            .onFailure { message = "Could not save your preference." }
                    },
                )
            }
            var customize by remember { mutableStateOf(false) }
            HorizontalDivider(color = CardBorder)
            TextButton({ customize = !customize }) {
                Icon(ShellIcons.Keyboard, null)
                Spacer(Modifier.width(8.dp))
                Text(if (customize) "Hide shortcut keys" else "Customize shortcut keys")
            }
            if (customize) {
                OutlinedTextField(
                    keys,
                    { keys = it.take(240) },
                    Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Keys separated by spaces") },
                    placeholder = { Text("Tab Ctrl ← ↑ ↓ → Esc F1") },
                )
                FilledTonalButton({
                    runCatching { storage.note("keys", keys.trim()) }
                        .onSuccess {
                            message = "Shortcut keys saved"
                            customize = false
                        }
                        .onFailure { message = "Could not save shortcuts." }
                }) {
                    Text("Save shortcuts")
                }
            }
            if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
    close?.let { t ->
        Ask("Disconnect shell?", "Unsaved shell work may stop.", { close = null }) {
            vm.close(t.id)
        }
    }
}
