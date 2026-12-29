package com.shelly.app.ui.library

import com.shelly.app.ui.components.SwitchRow
import com.shelly.app.ui.components.matchesHost

import com.shelly.app.ui.components.ShellyHostRow

import com.shelly.app.ui.design.*

import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.Pose
import com.shelly.app.ui.components.ShellSwitch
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
import com.shelly.app.ui.components.LocalWorkspace
import com.shelly.app.ui.components.ShellySearchBar
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.components.WorkspaceStart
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
                for (opt in type.split("|")) ShellyFilter(
                    values[name] == opt,
                    { values[name] = opt },
                    { Text(opt) },
                )
            }
        else
            ShellyField(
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
internal fun Automation(addHost: () -> Unit, back: () -> Unit) {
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
    var section by remember { mutableStateOf("Build") }
    var total by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var stopPrompt by remember { mutableStateOf(false) }
    var canceled by remember { mutableStateOf(false) }
    var runStatus by remember { mutableStateOf("") }
    var completedRecovery by remember { mutableStateOf("") }
    var reviewedRecovery by remember { mutableStateOf("") }
    var completed by remember { mutableStateOf("") }
    val commands = remember(code) { code.lines().filter { it.isNotBlank() } }
    val template = commands.getOrNull(step).orEmpty()
    val resolved = remember(template, values.toMap()) { runCatching { resolve(template, values) } }
    fun persist(next: JSONArray) {
        runCatching { storage.note("runbooks", next.toString()) }
            .onSuccess {
                books = next
                status = "Runbooks updated"
            }
            .onFailure { saveError = "Could not save runbooks on this device." }
    }
    fun request(targets: List<Host>, cmd: String, howToRecover: String = recovery) {
        reviewedRecovery = howToRecover
        pending = targets.toList()
        reviewed = cmd
    }
    fun executeNow(targets: List<Host>, cmd: String) {
        val timeout = seconds.toIntOrNull()?.coerceIn(1, 300) ?: 30
        reports.clear()
        completedRecovery = reviewedRecovery
        completed = cmd
        total = targets.size
        section = "Results"
        canceled = false
        runStatus = "Running on ${targets.size} hosts"
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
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
                    runStatus =
                        if (reports.all { it.code == 0 })
                            "Step finished. Verify the results before continuing."
                        else "Paused after a failure. Review recovery instructions."
                } finally {
                    running = null
                }
            }
        running = job
        job.start()
    }
    androidx.activity.compose.BackHandler(running != null) { stopPrompt = true }
    ToolPage(
        "Automation",
        { if (running != null) stopPrompt = true else back() },
        listOf("Build", "Targets", "Results"),
        section,
        { section = it },
        automationGuide,
        running != null,
    ) {
        if (section == "Build") {
            if (status.isNotBlank()) Text(status, color = ShellColors.Accent)

            Panel("Command library", symbol = ShellIcons.DataObject) {
                val starters = starter.entries.toList()
                for ((i, pair) in starters.chunked(2).withIndex()) {
                    if (!showAll && i > 0) break
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for ((label, cmd) in pair) {
                            ShellySecondaryButton(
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
                ShellyTextButton({ showAll = !showAll }, Modifier.fillMaxWidth()) {
                    Text(
                        if (showAll) "Show fewer"
                        else "All commands · ${starters.size+snippets.size}"
                    )
                    ShellIcon(if (showAll) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null)
                }
                if (showAll)
                    for (s in snippets) {
                        ShellyTextButton({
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
                        ShellyTextButton({
                            name = book.getString("name")
                            code = book.getString("code")
                            notes = book.optString("notes")
                            recovery = book.optString("recovery")
                            step = 0
                        }) {
                            Text(book.getString("name"))
                        }
                        ShellyTextButton({ pendingRemove = i }) { Text("Remove") }
                    }
                }
            }
            Panel(
                "Runbook",
                "One command per line. Review each step before it runs.",
                ShellIcons.PlayCircle,
            ) {
                ShellyField(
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
                            ShellyFilter(i == step, { step = i }, { Text("Step ${i+1}") })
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
                                Modifier.padding(12.dp),
                                color =
                                    if (resolved.isSuccess) ShellColors.Online
                                    else ShellColors.Amber,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono),
                            )
                        }
                    }
                ShellyTextButton({ details = !details }) {
                    ShellIcon(if (details) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null)
                    Text("Notes & saving")
                }
                if (details) {
                    Text(
                        "Use {{name}}, {{file:path}}, {{n:number}} or {{choice:a|b}} as separate arguments.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ShellColors.TextLo,
                    )
                    ShellyField(
                        name,
                        { name = it },
                        Modifier.fillMaxWidth(),
                        label = { Text("Title") },
                        singleLine = true,
                    )
                    ShellyField(
                        notes,
                        { notes = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Notes and expected results") },
                    )
                    ShellyField(
                        recovery,
                        { recovery = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Recovery instructions") },
                    )
                    Actions {
                        ShellyTextButton(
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
                        ShellyTextButton(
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
            ShellyButton({ section = "Targets" }, Modifier.fillMaxWidth(), enabled = resolved.isSuccess) {
                Text(
                    if (commands.size > 1) "Choose targets for step ${step+1}" else "Choose targets"
                )
            }
        } else if (section == "Targets") {
            if (hosts.isEmpty())
                WorkspaceStart(
                    Pose.Targets,
                    "Add your first host",
                    "Save a server before choosing targets.",
                    "Add a host",
                    addHost,
                )
            else {
                Panel(
                    if (commands.isEmpty()) "No command selected"
                    else "Step ${step+1} of ${commands.size}",
                    symbol = ShellIcons.Terminal,
                ) {
                    Text(
                        resolved.getOrNull() ?: "Open Build to complete your command.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono),
                        color = ShellColors.TextLo,
                    )
                }
                Panel(
                    "Targets · ${picked.size}",
                    "Groups skip production hosts. Select those individually for extra review.",
                    ShellIcons.Dns,
                    ShellColors.Sky,
                ) {
                    ShellySearchBar(
                        query,
                        { query = it },
                        "Search hosts",
                        Modifier.fillMaxWidth(),
                        compact = true,
                    )
                    Actions {
                        hosts
                            .flatMap { it.tags + it.group }
                            .distinct()
                            .forEach { tag ->
                                ShellyTextButton({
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
                    val matches = remember(hosts, query) {
                        val term = query.trim()
                        hosts.filter { it.matchesHost(term) }
                    }
                    if (matches.isEmpty()) Text("No matching hosts", color = ShellColors.TextLo)
                    for (h in matches) key(h.id) {
                        var protected by remember { mutableStateOf(production(h.id)) }
                        HorizontalDivider(color = CardBorder)
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ShellyCheckRow(
                                picked.any { it.id == h.id },
                                { selected ->
                                    picked.removeAll { it.id == h.id }
                                    if (selected) picked.add(h)
                                },
                                Modifier.weight(1f),
                            ) { ShellyHostRow(h, padding = PaddingValues(top = 10.dp, bottom = 10.dp, end = ItemGap)) }
                            ShellyFilter(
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
                }
                Panel("Execution", symbol = ShellIcons.Tune) {
                    ShellyTextButton({ options = !options }) {
                        ShellIcon(ShellIcons.Tune, null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            (if (parallel) "Parallel" else "Sequential") + " · ${seconds}s timeout"
                        )
                    }
                    if (options) {
                        SwitchRow("Run in parallel", "Up to three hosts at a time", parallel, { parallel = it },
                            contentPadding = PaddingValues(0.dp))
                        SwitchRow("Stop on error", "Skip pending hosts after a failure", stop, { stop = it },
                            contentPadding = PaddingValues(0.dp))
                        ShellyField(
                            seconds,
                            { seconds = it },
                            singleLine = true,
                            isError = (seconds.toIntOrNull() ?: 0) !in 1..300,
                            label = { Text("Timeout · 1–300 seconds") },
                        )
                    }
                    ShellyButton(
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
        } else if (total == 0) {
            WorkspaceStart(
                Pose.Runs,
                "No runs yet",
                "Build a command, then review the selected hosts before running it.",
                "Open Build",
            ) {
                section = "Build"
            }
        } else {
            RunSummary(completed, runStatus, reports, total, canceled)
            if (running != null)
                ShellySecondaryButton({ stopPrompt = true }, Modifier.fillMaxWidth()) {
                    Text("Stop batch", color = ShellColors.Danger)
                }
            if (reports.any { it.code != 0 } && completedRecovery.isNotBlank())
                Panel("Recovery", completedRecovery, ShellIcons.Restart)
            for (r in reports) key(r.host.id) {
                val color =
                    when (r.code) {
                        0 -> ShellColors.Online
                        -2 -> ShellColors.Amber
                        else -> ShellColors.Danger
                    }
                Panel(
                    r.host.label,
                    r.host.endpoint,
                    if (r.code == 0) ShellIcons.CheckCircle else ShellIcons.Info,
                    color,
                ) {
                    Text(
                        when (r.code) {
                            -2 -> "Skipped"
                            -1 -> "Failed"
                            else -> "Exit ${r.code}"
                        } + " · ${r.elapsed} ms",
                        color = color,
                    )
                    if (r.output.isNotBlank())
                        SelectionContainer {
                            Text(
                                r.output,
                                Modifier.fillMaxWidth()
                                    .heightIn(max = 240.dp)
                                    .verticalScroll(rememberScrollState())
                                    .background(ShellColors.Ink, ControlShape)
                                    .padding(12.dp),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                            )
                        }
                    if (r.code != 0 && running == null)
                        ShellyTextButton({ request(listOf(r.host), completed, completedRecovery) }) {
                            Text("Review retry")
                        }
                }
            }
            if (running == null)
                ShellySecondaryButton({ section = "Build" }, Modifier.fillMaxWidth()) {
                    Text("Return to runbook")
                }
        }
    }
    if (stopPrompt)
        ShellyConfirmation(
            "Stop batch?",
            "This stops local work. Commands already sent may keep running on the server.",
            { stopPrompt = false },
        ) {
            if (running != null) {
                canceled = true
                running?.cancel()
                runStatus = "Stopped locally. Check the remote state."
            }
        }
    if (pendingRemove >= 0) {
        val i = pendingRemove
        ShellyConfirmation(
            "Remove runbook?",
            books.optJSONObject(i)?.optString("name").orEmpty(),
            { pendingRemove = -1 },
        ) {
            persist(JSONArray(books.toString()).apply { remove(i) })
        }
    }
    if (saveError.isNotEmpty())
        ShellyAlert(
            onDismissRequest = { saveError = "" },
            text = { Text(saveError) },
            confirmButton = { ShellyTextButton({ saveError = "" }) { Text("OK") } },
        )
    if (pending.isNotEmpty()) {
        val targets = pending
        val cmd = reviewed
        val detail =
            targets.joinToString("\n") {
                (if (production(it.id)) "PRODUCTION · " else "") + it.endpoint
            } + "\n\n" + cmd
        ShellyAlert(presentation = Presentation.Action, ownsScroll = true,
            onDismissRequest = {
                pending = emptyList()
                extra = false
            },
            title = {
                Text(
                    if (extra) "Confirm production action"
                    else if (targets.size == 1) "Run on 1 host?"
                    else "Run on ${targets.size} hosts?"
                )
            },
            text = { Text(detail, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodyMedium.copy(fontFamily = com.shelly.app.ui.theme.Mono)) },
            confirmButton = {
                ShellyButton({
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
                ShellyTextButton({
                    pending = emptyList()
                    extra = false
                }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
internal fun RunSummary(
    command: String,
    status: String,
    reports: List<Report>,
    total: Int,
    canceled: Boolean,
) {
    val passed = reports.count { it.code == 0 }
    val skipped = reports.count { it.code == -2 }
    Panel(
        "${reports.size} of $total " + if (total == 1) "host" else "hosts",
        status,
        ShellIcons.Activity,
        if (canceled || reports.any { it.code != 0 }) ShellColors.Amber else ShellColors.Online,
    ) {
        ShellyProgress(
            progress = { reports.size.toFloat() / total.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((label, tint) in
                listOf(
                    "$passed passed" to ShellColors.Online,
                    "${reports.size-passed-skipped} failed" to ShellColors.Danger,
                    "$skipped skipped" to ShellColors.Amber,
                )) {
                Text(
                    label,
                    Modifier.weight(1f)
                        .background(tint.copy(alpha = .11f), ControlShape)
                        .padding(8.dp),
                    color = tint,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        if (canceled && total > reports.size)
            Text("${total-reports.size} without a result", color = ShellColors.Amber)
        SelectionContainer {
            Text(command, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono))
        }
    }
}
