package com.shelly.app.ui.library

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.shelly.app.data.*
import com.shelly.app.ui.navigation.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*
import org.json.*

internal val variable = Regex("""\{\{([a-zA-Z_][a-zA-Z_0-9]*)(?::([^{}]+))?}}""")

internal fun resolve(command: String, values: Map<String, String>): String {
    val resolved =
        variable.replace(command) { match ->
            val key = match.groupValues[1]
            val type = match.groupValues[2]
            val value = values[key].orEmpty()
            require(value.isNotBlank() && value.none { it.isISOControl() }) { "Enter $key" }
            when (type) {
                "number" -> require(value.toLongOrNull() != null) { "Enter a whole number" }
                "path" -> require(value.startsWith("/")) { "Use an absolute path" }
                "",
                "text" -> Unit
                else -> require(value in type.split("|")) { "Choose $key" }
            }
            // A shell-quoted value is only safe outside quoting and command substitutions.
            val prefix = command.take(match.range.first)
            var quoted: Char? = null
            var escaped = false
            for (c in prefix) {
                when {
                    escaped -> escaped = false
                    c == '\\' && quoted != '\'' -> escaped = true
                    quoted == c -> quoted = null
                    quoted == null && c in "'\"" -> quoted = c
                }
            }
            require(quoted == null && !escaped && '`' !in prefix && !prefix.contains("$(")) {
                "Keep parameters outside quotes and command substitutions"
            }
            val before = prefix.lastOrNull()
            val after = command.drop(match.range.last + 1).firstOrNull()
            require(
                (before == null || before.isWhitespace()) && (after == null || after.isWhitespace())
            ) {
                "Use standalone placeholders outside quotes"
            }
            quote(value)
        }
    require(resolved.isNotBlank() && !resolved.contains("{{")) { "Check command template" }
    return resolved
}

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

internal fun production(id: String) = storage.note("prod.$id") == "yes"

@Composable
internal fun Automation(back: () -> Unit) {
    val hosts by device.hosts.collectAsState()
    val snippets by device.snippets.collectAsState()
    val scope = rememberCoroutineScope()
    val picked = remember { mutableStateListOf<Host>() }
    var code by remember { mutableStateOf("") }
    val values = remember(code) { mutableStateMapOf<String, String>() }
    var parallel by remember { mutableStateOf(true) }
    var stop by remember { mutableStateOf(true) }
    var seconds by remember { mutableStateOf("30") }
    var running by remember { mutableStateOf<Job?>(null) }
    val reports = remember { mutableStateListOf<Report>() }
    var pending by remember { mutableStateOf(emptyList<Host>()) }
    var reviewed by remember { mutableStateOf("") }
    var extra by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    var recovery by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var step by remember { mutableIntStateOf(0) }
    var books by remember { mutableStateOf(JSONArray(storage.note("runbooks").ifBlank { "[]" })) }
    var status by remember { mutableStateOf("") }
    var completed by remember { mutableStateOf("") }
    val commands = code.lines().filter { it.isNotBlank() }
    val template = commands.getOrNull(step).orEmpty()
    val resolved = runCatching { resolve(template, values) }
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
            Panel("Command library", "Use a snippet or add a starter to the current runbook.") {
                Actions {
                    starter.forEach { (label, cmd) ->
                        OutlinedButton({
                            code = listOf(code, cmd).filter(String::isNotBlank).joinToString("\n")
                            step = 0
                        }) {
                            Text(label)
                        }
                    }
                }
                Actions {
                    snippets.forEach { s ->
                        TextButton({
                            code = s.command
                            step = 0
                            name = s.title
                        }) {
                            Text(s.title)
                        }
                    }
                }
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
                        TextButton({
                            val new = JSONArray(books.toString())
                            new.remove(i)
                            books = new
                            storage.note("runbooks", new.toString())
                        }) {
                            Text("Remove")
                        }
                    }
                }
            }
            Panel(
                "Runbook",
                "Each nonempty line runs independently. Review and approve each step. Use {{name}}, {{file:path}}, {{n:number}} or {{choice:a|b}} as standalone arguments.",
            ) {
                OutlinedTextField(name, { name = it }, label = { Text("Title") })
                OutlinedTextField(
                    code,
                    {
                        code = it
                        step = 0
                    },
                    label = { Text("Steps") },
                    minLines = 2,
                )
                OutlinedTextField(
                    notes,
                    { notes = it },
                    label = { Text("Notes and expected results") },
                )
                OutlinedTextField(
                    recovery,
                    { recovery = it },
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
                            storage.note("runbooks", next.toString())
                            books = next
                            status = "Saved"
                        },
                        enabled = name.isNotBlank() && commands.isNotEmpty(),
                    ) {
                        Text("Save runbook")
                    }
                    TextButton(
                        {
                            scope.launch {
                                device.saveSnippet(
                                    Snippet(UUID.randomUUID().toString(), name, code)
                                )
                                status = "Snippet saved"
                            }
                        },
                        enabled = name.isNotBlank() && code.isNotBlank(),
                    ) {
                        Text("Save snippet")
                    }
                }
                Actions {
                    commands.forEachIndexed { i, _ ->
                        FilterChip(i == step, { step = i }, { Text("Step ${i+1}") })
                    }
                }
                Inputs(template, values)
                SelectionContainer {
                    Text(resolved.getOrNull() ?: resolved.exceptionOrNull()?.message.orEmpty())
                }
            }
            Panel(
                "Targets · ${picked.size}",
                "Production hosts require individual selection and additional confirmation.",
            ) {
                Actions {
                    hosts
                        .flatMap { it.tags + it.group }
                        .distinct()
                        .forEach { tag ->
                            TextButton({
                                picked.clear()
                                picked.addAll(
                                    hosts.filter {
                                        (it.group == tag || tag in it.tags) && !production(it.id)
                                    }
                                )
                            }) {
                                Text(tag)
                            }
                        }
                }
                for (h in hosts) key(h.id) {
                    var protected by remember { mutableStateOf(production(h.id)) }
                    Actions {
                        Checkbox(
                            picked.any { it.id == h.id },
                            { selected ->
                                picked.removeAll { it.id == h.id }
                                if (selected) picked.add(h)
                            },
                        )
                        Text(h.label)
                        FilterChip(
                            protected,
                            {
                                protected = !protected
                                storage.note("prod." + h.id, if (protected) "yes" else "")
                                picked.removeAll { it.id == h.id }
                            },
                            { Text(if (protected) "PRODUCTION" else "Mark production") },
                        )
                    }
                }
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
                Button(
                    { request(picked, resolved.getOrThrow()) },
                    enabled =
                        picked.isNotEmpty() &&
                            resolved.isSuccess &&
                            (seconds.toIntOrNull() ?: 0) in 1..300,
                ) {
                    Text("Review step")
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
