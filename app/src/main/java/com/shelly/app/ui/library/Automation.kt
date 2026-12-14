package com.shelly.app.ui.library

import com.shelly.app.ui.components.LocalWorkspace
import com.shelly.app.ui.components.ShellIcons
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.*
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.navigation.*
import com.shelly.app.ui.theme.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*
import org.json.*

@Composable
internal fun Inputs(template: String, values: MutableMap<String, String>) {
    for (v in variable.findAll(template).distinctBy { it.groupValues[1] }) {
        val name = v.groupValues[1]
        val type = v.groupValues[2]
        if (type.contains('|'))
            Actions {
                for (opt in type.split("|")) FilterChip(
                    values[name] == opt,
                    { values[name] = opt },
                    { Text(opt) },
                )
            }
        else
            OutlinedTextField(
                values[name].orEmpty(),
                { values[name] = it },
                label = { Text("$name $type") },
                singleLine = true,
            )
    }
}

private val starter =
    mapOf(
        "Disk usage" to "df -h",
        "Directory size" to "du -sh -- {{folder:path}}",
        "Service logs" to "journalctl --no-pager -u {{service}} -n {{lines:number}}",
        "Server uptime" to "uptime",
        "Git branch" to "git status --short --branch",
        "Container status" to "docker ps",
        "Environment" to "uname -a",
        "Memory" to "free -h",
        "Web service" to "systemctl status {{server:nginx|apache2}} --no-pager",
    )

internal data class Report(val host: Host, val output: String, val code: Int, val elapsed: Long)

internal suspend fun batch(
    hosts: List<Host>,
    parallel: Int,
    stop: Boolean,
    run: suspend (Host) -> Report,
    report: (Report) -> Unit,
) = coroutineScope {
    require(parallel in 1..3)
    val slots = Semaphore(parallel)
    val halted = java.util.concurrent.atomic.AtomicBoolean(false)
    hosts.forEach { host ->
        launch {
            slots.withPermit {
                if (!halted.get()) {
                    val r = run(host)
                    if (stop && r.code != 0) halted.set(true)
                    report(r)
                } else report(Report(host, "Skipped after failure", -2, 0))
            }
        }
    }
}

@Composable
internal fun Automation(back: () -> Unit) {
    val hosts by device.hosts.collectAsState()
    val snippets by device.snippets.collectAsState()
    val scope = rememberCoroutineScope()
    val picked = remember { mutableStateListOf<Host>() }
    var code by remember { mutableStateOf("") }
    val values = remember(code) { mutableStateMapOf<String, String>() }
    val defaults = LocalWorkspace.current
    var parallel by remember { mutableStateOf(defaults.parallel) }
    var stop by remember { mutableStateOf(defaults.stopOnError) }
    var seconds by remember { mutableStateOf(defaults.timeoutSeconds.toString()) }
    var running by remember { mutableStateOf<Job?>(null) }
    val reports = remember { mutableStateListOf<Report>() }
    var pending by remember { mutableStateOf(emptyList<Host>()) }
    var reviewed by remember { mutableStateOf("") }
    var extra by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    var recovery by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var step by remember { mutableIntStateOf(0) }
    val loaded = remember {
        runCatching {
            val rows = JSONArray(storage.note("runbooks").ifBlank { "[]" })
            repeat(rows.length()) { i ->
                rows.getJSONObject(i).apply {
                    getString("name")
                    getString("code")
                }
            }
            rows
        }
    }
    var books by remember { mutableStateOf(loaded.getOrDefault(JSONArray())) }
    var details by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableIntStateOf(-1) }
    var saveError by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var completed by remember { mutableStateOf("") }
    val commands = code.lines().filter { it.isNotBlank() }
    val template = commands.getOrNull(step).orEmpty()
    val resolved = runCatching { resolve(template, values) }
    fun persist(next: JSONArray) {
        runCatching { storage.note("runbooks", next.toString()) }
            .onSuccess {
                books = next
                status = "Runbooks updated"
            }
            .onFailure { saveError = "Could not save runbooks on this device." }
    }
    fun request(targets: List<Host>, cmd: String) {
        pending = targets.toList()
        reviewed = cmd
    }
    fun executeNow(targets: List<Host>, cmd: String) {
        val timeout = seconds.toIntOrNull()?.coerceIn(1, 300) ?: 30
        reports.clear()
        completed = cmd
        status = "Running on ${targets.size} hosts"
        running =
            scope.launch {
                try {
                    batch(
                        targets,
                        if (parallel) 3 else 1,
                        stop,
                        { h ->
                            val start = android.os.SystemClock.elapsedRealtime()
                            val r =
                                try {
                                    check(
                                        device.host(h.id) == h ||
                                            device.host(h.id)?.endpoint == h.endpoint
                                    ) {
                                        "Host changed"
                                    }
                                    device.execute(h.id, cmd, timeout)
                                } catch (e: Exception) {
                                    currentCoroutineContext().ensureActive()
                                    ResultText(e.message ?: "Failed", -1)
                                }
                            Report(
                                h,
                                r.output.take(32000),
                                r.exit,
                                android.os.SystemClock.elapsedRealtime() - start,
                            )
                        },
                        { reports.add(it) },
                    )
                    status =
                        if (reports.all { it.code == 0 })
                            "Step finished. Verify the results before continuing."
                        else "Paused after a failure. Review recovery instructions."
                } finally {
                    running = null
                }
            }
    }
    Page("Automation", back) {
        if (running == null) {
            Panel("Command library", symbol = ShellIcons.DataObject) {
                val starters = starter.entries.toList()
                for ((i, pair) in starters.chunked(2).withIndex()) {
                    if (!showAll && i > 0) break
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for ((label, cmd) in pair) {
                            FilledTonalButton(
                                {
                                    step = commands.size
                                    code =
                                        listOf(code, cmd)
                                            .filter(String::isNotBlank)
                                            .joinToString("\n")
                                },
                                Modifier.weight(1f),
                                contentPadding = PaddingValues(8.dp),
                            ) {
                                Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                TextButton({ showAll = !showAll }, Modifier.fillMaxWidth()) {
                    Text(
                        if (showAll) "Show fewer"
                        else "All commands · ${starters.size+snippets.size}"
                    )
                    Icon(if (showAll) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null)
                }
                if (showAll)
                    for (s in snippets) {
                        TextButton({
                            step = commands.size
                            code =
                                listOf(code, s.command)
                                    .filter(String::isNotBlank)
                                    .joinToString("\n")
                            if (name.isBlank()) name = s.title
                        }) {
                            Text(s.title)
                        }
                    }
                if (loaded.isFailure)
                    Text(
                        "Saved runbooks are unavailable. Your data has been kept.",
                        color = ShellColors.Amber,
                    )
                for (i in 0 until books.length()) {
                    val book = books.getJSONObject(i)
                    Actions {
                        TextButton({
                            name = book.getString("name")
                            code = book.getString("code")
                            notes = book.optString("notes")
                            recovery = book.optString("recovery")
                            step = 0
                        }) {
                            Text(book.getString("name"))
                        }
                        TextButton({ pendingRemove = i }) { Text("Remove") }
                    }
                }
            }
            Panel("Runbook", "One command per line. Review each step before it runs.", ShellIcons.PlayCircle) {
                OutlinedTextField(
                    code,
                    {
                        code = it
                        step = 0
                    },
                    Modifier.fillMaxWidth(),
                    label = { Text("Steps") },
                    placeholder = { Text("Enter a command") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono),
                    minLines = 2,
                    maxLines = 7,
                )
                if (commands.size > 1)
                    Actions {
                        commands.forEachIndexed { i, _ ->
                            FilterChip(i == step, { step = i }, { Text("Step ${i+1}") })
                        }
                    }
                Inputs(template, values)
                if (commands.isNotEmpty())
                    Surface(
                        Modifier.fillMaxWidth(),
                        color = ShellColors.Ink,
                        shape = ControlShape,
                    ) {
                        SelectionContainer {
                            Text(
                                resolved.getOrNull()?.let { "$ " + it }
                                    ?: resolved.exceptionOrNull()?.message.orEmpty(),
                                Modifier.padding(14.dp),
                                color =
                                    if (resolved.isSuccess) ShellColors.Online
                                    else ShellColors.Amber,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono),
                            )
                        }
                    }
                TextButton({ details = !details }) {
                    Icon(if (details) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null)
                    Text("Notes & saving")
                }
                if (details) {
                    Text(
                        "Use {{name}}, {{file:path}}, {{n:number}} or {{choice:a|b}} as separate arguments.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ShellColors.TextLo,
                    )
                    OutlinedTextField(
                        name,
                        { name = it },
                        Modifier.fillMaxWidth(),
                        label = { Text("Title") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        notes,
                        { notes = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Notes and expected results") },
                    )
                    OutlinedTextField(
                        recovery,
                        { recovery = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Recovery instructions") },
                    )
                    Actions {
                        TextButton(
                            {
                                val next = JSONArray(books.toString())
                                for (i in next.length() - 1 downTo 0) if (
                                    next.getJSONObject(i).getString("name") == name
                                )
                                    next.remove(i)
                                next.put(
                                    JSONObject()
                                        .put("name", name)
                                        .put("code", code)
                                        .put("notes", notes)
                                        .put("recovery", recovery)
                                )
                                persist(next)
                            },
                            enabled = loaded.isSuccess && name.isNotBlank() && commands.isNotEmpty(),
                        ) {
                            Text("Save runbook")
                        }
                        TextButton(
                            {
                                scope.launch {
                                    try {
                                        device.saveSnippet(
                                            Snippet(UUID.randomUUID().toString(), name, code)
                                        )
                                        status = "Snippet saved"
                                    } catch (e: Exception) {
                                        currentCoroutineContext().ensureActive()
                                        saveError = "Could not save this snippet."
                                    }
                                }
                            },
                            enabled = name.isNotBlank() && code.isNotBlank(),
                        ) {
                            Text("Save snippet")
                        }
                    }
                }
            }
            Panel(
                "Targets · ${picked.size}",
                if (hosts.isEmpty()) "Add a host on Home to run commands."
                else
                    "Select hosts individually or choose a group. Production hosts require separate approval.",
            ) {
                if (hosts.isNotEmpty()) {
                    Actions {
                        hosts
                            .flatMap { it.tags + it.group }
                            .distinct()
                            .forEach { tag ->
                                TextButton({
                                    picked.clear()
                                    picked.addAll(
                                        hosts.filter {
                                            (it.group == tag || tag in it.tags) &&
                                                !production(it.id)
                                        }
                                    )
                                }) {
                                    Text(tag)
                                }
                            }
                    }
                    for (h in hosts) key(h.id) {
                        var protected by remember { mutableStateOf(production(h.id)) }
                        HorizontalDivider(color = CardBorder)
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                picked.any { it.id == h.id },
                                { selected ->
                                    picked.removeAll { it.id == h.id }
                                    if (selected) picked.add(h)
                                },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(h.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    h.endpoint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ShellColors.TextLo,
                                )
                            }
                            FilterChip(
                                protected,
                                {
                                    runCatching {
                                            storage.note(
                                                "prod." + h.id,
                                                if (!protected) "yes" else "",
                                            )
                                        }
                                        .onSuccess {
                                            protected = !protected
                                            picked.removeAll { it.id == h.id }
                                        }
                                        .onFailure {
                                            saveError = "Could not change production protection."
                                        }
                                },
                                { Text(if (protected) "Production" else "Mark prod") },
                            )
                        }
                    }
                    TextButton({ options = !options }) {
                        Icon(ShellIcons.Tune, null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            (if (parallel) "Parallel" else "Sequential") + " · ${seconds}s timeout"
                        )
                    }
                    if (options) {
                        Actions {
                            Switch(parallel, { parallel = it })
                            Text(if (parallel) "Parallel · up to 3" else "Sequential")
                        }
                        Actions {
                            Switch(stop, { stop = it })
                            Text("Stop scheduling on error")
                        }
                        OutlinedTextField(
                            seconds,
                            { seconds = it },
                            label = { Text("Timeout · 1–300 seconds") },
                        )
                    }
                    Button(
                        { resolved.getOrNull()?.let { request(picked, it) } },
                        Modifier.fillMaxWidth(),
                        enabled =
                            picked.isNotEmpty() &&
                                resolved.isSuccess &&
                                (seconds.toIntOrNull() ?: 0) in 1..300,
                    ) {
                        Text(if (commands.size > 1) "Review step ${step+1}" else "Review step")
                    }
                }
            }
        } else
            Button({
                running?.cancel()
                status = "Canceled locally. Check remote state."
            }) {
                Text("Stop batch")
            }
        Text(status)
        if (reports.isNotEmpty()) Text(completed)
        for (r in reports) Panel(r.host.label, "Exit ${r.code} · ${r.elapsed} ms") {
            SelectionContainer { Text(r.output) }
            if (r.code != 0 && running == null)
                TextButton({ request(listOf(r.host), completed) }) { Text("Review retry") }
        }
    }
    if (pendingRemove >= 0) {
        val i = pendingRemove
        Ask(
            "Remove runbook?",
            books.optJSONObject(i)?.optString("name").orEmpty(),
            { pendingRemove = -1 },
        ) {
            persist(JSONArray(books.toString()).apply { remove(i) })
        }
    }
    if (saveError.isNotEmpty())
        AlertDialog(
            onDismissRequest = { saveError = "" },
            text = { Text(saveError) },
            confirmButton = { TextButton({ saveError = "" }) { Text("OK") } },
        )
    if (pending.isNotEmpty()) {
        val targets = pending
        val cmd = reviewed
        val detail =
            targets.joinToString("\n") {
                (if (production(it.id)) "PRODUCTION · " else "") + it.endpoint
            } + "\n\n" + cmd
        AlertDialog(
            onDismissRequest = {
                pending = emptyList()
                extra = false
            },
            title = {
                Text(if (extra) "Confirm production action" else "Run on ${targets.size} hosts?")
            },
            text = { Text(detail, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                Button({
                    if (!extra && targets.any { production(it.id) }) extra = true
                    else {
                        extra = false
                        pending = emptyList()
                        executeNow(targets, cmd)
                    }
                }) {
                    Text(
                        if (!extra && targets.any { production(it.id) }) "Review production"
                        else "Run"
                    )
                }
            },
            dismissButton = {
                TextButton({
                    pending = emptyList()
                    extra = false
                }) {
                    Text("Cancel")
                }
            },
        )
    }
}
