package com.shelly.app.ui.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shelly.app.data.*
import com.shelly.app.ui.terminal.*
import com.shelly.app.ui.theme.ShellColors
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun Page(
    title: String,
    back: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (back != null) TextButton(back) { Text("‹  Back") }
        Text(title, style = MaterialTheme.typography.headlineMedium)
        content()
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
internal fun Panel(
    title: String,
    detail: String = "",
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = ShellColors.Surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail.isNotBlank())
                Text(detail, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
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
) {
    val scope = rememberCoroutineScope()
    var retry by remember { mutableStateOf(storage.note("retry") != "off") }
    var keys by remember { mutableStateOf(storage.note("keys")) }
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
                            val s = saved.getJSONObject(i)
                            hosts
                                .find {
                                    it.id == s.getString("id") &&
                                        it.endpoint == s.getString("endpoint")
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
                        saved = JSONArray()
                        storage.note("sessions", "")
                    }) {
                        Text("Dismiss")
                    }
                }
            }
        if (hosts.isEmpty()) Text("Add a host on Home to start a shell.")
        for (t in tabs) {
            val h = hosts.find { it.id == t.hostId } ?: continue
            val state by t.status.collectAsState()
            var rename by remember(t) { mutableStateOf(false) }
            Panel(h.label + " " + t.title, state.message + (t.mux?.let { " · tmux $it" } ?: "")) {
                if (rename)
                    OutlinedTextField(
                        t.title,
                        { t.title = it.take(32) },
                        label = { Text("Tab name") },
                        singleLine = true,
                    )
                Actions {
                    Button({ open(t.id) }) { Text("Resume") }
                    TextButton({
                        vm.create(h.id)
                        open(vm.active.value!!)
                    }) {
                        Text("Duplicate")
                    }
                    TextButton({ rename = !rename }) { Text(if (rename) "Done" else "Rename") }
                    TextButton({ vm.move(t.id, -1) }) { Text("Earlier") }
                    TextButton({ vm.move(t.id, 1) }) { Text("Later") }
                    TextButton({ close = t }) { Text("Close") }
                }
            }
        }
        for (key in storage.extras().filter { it.startsWith("draft.") }) {
            val d = runCatching { JSONObject(storage.note(key)) }.getOrNull() ?: continue
            val h =
                hosts.find {
                    it.id == d.optString("host") && it.endpoint == d.optString("endpoint")
                } ?: continue
            TextButton({ recover(h.id, d.getString("folder"), d.getString("file")) }) {
                Text("Recover · " + h.label + " / " + d.optString("file"))
            }
        }
        for (id in files) TextButton({ showFile(id) }) {
            Text("Files · " + hosts.find { it.id == id }?.label)
        }
        for (h in hosts) key(h.id) {
            var mux by remember { mutableStateOf(false) }
            var name by remember { mutableStateOf("") }
            var list by remember { mutableStateOf("") }
            var kill by remember { mutableStateOf(false) }
            Panel(h.label, h.endpoint) {
                Actions {
                    FilledTonalButton({
                        vm.create(h.id)
                        open(vm.active.value!!)
                    }) {
                        Text("New shell")
                    }
                    TextButton({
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
                                open(vm.active.value!!)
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
        Panel("Terminal preferences") {
            Actions {
                Switch(
                    retry,
                    {
                        retry = it
                        storage.note("retry", if (it) "on" else "off")
                    },
                )
                Text("Auto reconnect")
            }
            OutlinedTextField(
                keys,
                { keys = it },
                label = { Text("Shortcut keys separated by spaces") },
                placeholder = { Text("Tab Ctrl ← ↑ ↓ → Esc F1") },
            )
            Button({ storage.note("keys", keys.trim()) }) { Text("Save shortcuts") }
        }
    }
    close?.let { t ->
        Ask("Disconnect shell?", "Unsaved shell work may stop.", { close = null }) {
            vm.close(t.id)
        }
    }
}
