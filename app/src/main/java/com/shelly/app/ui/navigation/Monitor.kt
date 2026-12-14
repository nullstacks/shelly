package com.shelly.app.ui.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import com.shelly.app.data.*
import com.shelly.app.ui.components.WorkspaceStart
import kotlinx.coroutines.*

internal val lastHealth = mutableStateMapOf<String, String>()
internal val probe =
    """
echo "· System"; uname -srmo
grep '^PRETTY_NAME=' /etc/os-release
echo "· Uptime and load"; uptime
echo "· Memory and swap"; free -m
echo "· Filesystems"; df -hP | head -40
echo "· Temperature (millidegrees C)"; cat /sys/class/thermal/thermal_zone*/temp 2>/dev/null || echo unavailable
echo "· CPU counters"; grep '^cpu' /proc/stat
echo "· Interfaces"; cat /proc/net/dev
echo "· Block devices"; cat /proc/diskstats
"""
        .trimIndent()

internal fun counters(raw: String): Map<String, Pair<Long, Long>> {
    val result = linkedMapOf<String, Pair<Long, Long>>()
    var section = ""
    for (line in raw.lines()) {
        if (line.startsWith("· ")) {
            section = line
            continue
        }
        val f = line.trim().split(Regex("\\s+"))
        runCatching {
            when (section) {
                "· CPU counters" -> {
                    val nums = f.drop(1).take(8).map { it.toLong() }
                    result[f[0]] = nums.sum() to nums[3] + nums.getOrElse(4) { 0L }
                }
                "· Interfaces" ->
                    if (f[0].endsWith(":")) result["Net " + f[0]] = f[1].toLong() to f[9].toLong()
                "· Block devices" ->
                    if (!f[2].startsWith("loop"))
                        result["Disk " + f[2]] = f[5].toLong() * 512 to f[9].toLong() * 512
            }
        }
    }
    return result
}

internal fun cpuPercent(delta: Long, idle: Long) =
    if (delta > 0) ((delta - idle) * 100f / delta).coerceIn(0f, 100f) else 0f

internal fun deltaText(old: String, raw: String, seconds: Long): Pair<Float, String> {
    val prev = counters(old)
    var cpu = 0f
    val lines =
        counters(raw).mapNotNull { (key, pair) ->
            val last = prev[key] ?: return@mapNotNull null
            val a = pair.first - last.first
            val b = pair.second - last.second
            if (a < 0 || b < 0) return@mapNotNull null
            if (key.startsWith("cpu")) {
                val n = cpuPercent(a, b)
                if (key == "cpu") cpu = n
                "$key  ${n.toInt()}%"
            } else "$key  ↓ ${(a/seconds).readableSize()}/s   ↑ ${(b/seconds).readableSize()}/s"
        }
    return cpu to lines.joinToString("\n")
}

internal fun monitorQuery(mode: String, target: String, filter: String): String =
    when (mode) {
        "Health" -> probe
        "Processes" ->
            "ps -eo pid,user,pcpu,pmem,etime,comm --sort=-" +
                (if (filter == "Memory") "pmem" else "pcpu") +
                " | head -100"
        "Services" -> "systemctl list-units --type=service --all --no-pager --no-legend"
        "Journal" ->
            "journalctl -n 150 --no-pager " +
                if (target.isBlank()) "" else "--unit=" + quote(target)
        "Docker",
        "Podman" -> mode.lowercase() + " ps -a --format '{{.ID}} {{.Names}} {{.Status}}'"
        else ->
            (if (mode == "Docker logs") "docker" else "podman") +
                " logs --tail 150 " +
                quote(target)
    }

@Composable
internal fun Monitor(hosts: List<Host>, newHost: () -> Unit, ask: ((String, String) -> Unit)?) {
    var host by remember { mutableStateOf(hosts.firstOrNull()?.id) }
    val h = hosts.find { it.id == host }
    var mode by remember(host) { mutableStateOf("Health") }
    var target by remember(host) { mutableStateOf("") }
    var filter by remember(host, mode) { mutableStateOf("") }
    var order by remember { mutableStateOf("CPU") }
    var paused by remember { mutableStateOf(false) }
    var interval by remember { mutableIntStateOf(5) }
    var reload by remember { mutableIntStateOf(0) }
    var output by remember(host, mode, target) { mutableStateOf("") }
    var warning by remember(host, mode) { mutableStateOf("") }
    var action by remember(host, mode) { mutableStateOf("") }
    var result by remember(host) { mutableStateOf("") }
    var waiting by remember { mutableStateOf(false) }
    val samples = remember(host) { mutableStateListOf<Float>() }
    var stamp by remember(host, mode, target) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val state by owner.lifecycle.currentStateFlow.collectAsState()
    LaunchedEffect(host, mode, target, order, paused, interval, reload, state, h?.endpoint) {
        if (h == null || paused || !state.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
            return@LaunchedEffect
        var previous = ""
        var time = 0L
        var connection: ConnectionChain? = null
        try {
            val chain =
                device.ssh.connect(h.id, com.shelly.app.di.ServiceLocator.hostTrust::confirm)
            connection = chain
            while (isActive) {
                val data = chain.execute(monitorQuery(mode, target, order))
                ensureActive()
                val now = android.os.SystemClock.elapsedRealtime()
                val (cpu, delta) =
                    deltaText(previous, data.output, ((now - time) / 1000).coerceAtLeast(1))
                if (mode == "Health" && delta.isNotEmpty()) {
                    samples.add(cpu)
                    if (samples.size > 60) samples.removeAt(0)
                }
                output =
                    if (mode == "Health")
                        data.output.substringBefore("· CPU counters") +
                            "\n" +
                            delta.ifEmpty { "Sampling CPU, network and disk…" }
                    else data.output
                previous = data.output
                time = now
                stamp = java.time.LocalTime.now().withNano(0).toString()
                if (mode == "Health" && delta.isNotEmpty() && data.exit == 0)
                    lastHealth[h.id] = "CPU ${cpu.toInt()}% · $stamp"
                warning =
                    if (data.exit == 0) ""
                    else "Unavailable or permission denied · exit ${data.exit}"
                if (data.exit != 0) break
                delay(interval * 1000L)
            }
        } catch (e: Exception) {
            ensureActive()
            warning = e.message ?: "Refresh failed"
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { connection?.close() }
        }
    }
    Page("Monitor") {
        if (hosts.isEmpty()) {
            WorkspaceStart(
                Icons.Rounded.MonitorHeart,
                "Monitor a server",
                "Add a Linux host to see live resource usage, inspect services and read logs over SSH.",
                "Add a host",
                newHost,
            )
            return@Page
        }
        HostSelector(hosts, h) { host = it.id }
        if (h != null) {
            Actions {
                for (name in
                    listOf(
                        "Health",
                        "Processes",
                        "Services",
                        "Journal",
                        "Docker",
                        "Podman",
                    )) FilterChip(
                    mode == name,
                    {
                        mode = name
                        target = ""
                    },
                    { Text(name) },
                )
            }
            Actions {
                TextButton({ paused = !paused }) { Text(if (paused) "Resume" else "Pause") }
                TextButton({
                    interval =
                        when (interval) {
                            5 -> 15
                            15 -> 30
                            else -> 5
                        }
                }) {
                    Text("${interval}s")
                }
                TextButton({
                    paused = false
                    reload++
                }) {
                    Text("Refresh")
                }
                Text(stamp)
            }
            if (warning.isNotEmpty())
                Panel("Refresh stopped", warning) {
                    FilledTonalButton({
                        paused = false
                        reload++
                    }) {
                        Text("Retry")
                    }
                }
            else if (output.isEmpty() && !paused) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (result.isNotEmpty()) Text(result)
            if (mode == "Health") {
                if (output.isNotBlank()) Overview(output, samples)
            } else {
                if (mode == "Processes")
                    TextButton({ order = if (order == "CPU") "Memory" else "CPU" }) {
                        Text("Sort · $order")
                    }
                OutlinedTextField(
                    filter,
                    { filter = it },
                    label = { Text("Filter $mode") },
                    singleLine = true,
                )
            }
            val lines =
                remember(output, filter) { output.lines().filter { it.contains(filter, true) } }
            val shown = lines.joinToString("\n")
            if (ask != null && shown.isNotBlank())
                TextButton({ ask(h.id, shown.takeLast(12000)) }) { Text("Review with AI") }
            if (mode in listOf("Services", "Processes", "Docker", "Podman")) {
                for (line in lines.take(100)) {
                    val fields = line.trim().split(Regex("\\s+"))
                    val id = fields.first()
                    if (
                        !id.matches(Regex("[a-zA-Z0-9_@][a-zA-Z0-9_.@-]*")) ||
                            warning.isNotEmpty() ||
                            (mode == "Processes" && (id.toIntOrNull() ?: 0) <= 1)
                    )
                        continue
                    Panel(id, line.trim().removePrefix(id)) {
                        Actions {
                            if (mode != "Processes")
                                TextButton({
                                    target = id
                                    mode = if (mode == "Services") "Journal" else "$mode logs"
                                }) {
                                    Text("Logs")
                                }
                            val verbs =
                                when (mode) {
                                    "Processes" -> listOf("Terminate")
                                    "Services" -> listOf("start", "stop", "restart")
                                    else -> listOf("start", "stop", "restart", "pause", "unpause")
                                }
                            for (verb in verbs) TextButton(
                                {
                                    action =
                                        when (mode) {
                                            "Processes" ->
                                                "test \"\$(ps -p $id -o comm=)\" = " +
                                                    quote(fields.drop(5).joinToString(" ")) +
                                                    " && kill -TERM $id"
                                            "Services" ->
                                                "systemctl --no-ask-password $verb " + quote(id)
                                            else -> mode.lowercase() + " $verb " + quote(id)
                                        }
                                },
                                enabled = !waiting,
                            ) {
                                Text(verb)
                            }
                        }
                    }
                }
            } else if (output.isNotBlank())
                Panel(
                    if (target.isBlank()) (if (mode == "Health") "System details" else mode)
                    else target
                ) {
                    var expanded by remember(host, mode) { mutableStateOf(false) }
                    if (mode == "Health")
                        TextButton({ expanded = !expanded }) {
                            Text(if (expanded) "Hide details" else "Show readings")
                        }
                    if (expanded || mode != "Health")
                        SelectionContainer {
                            Text(
                                shown.take(32000).ifEmpty {
                                    if (stamp == "") "Waiting for sample…"
                                    else "No matching entries"
                                },
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                }
            if (action.isNotEmpty()) {
                val cmd = action
                Ask("Run on ${h.label}?", h.endpoint + "\n" + cmd, { action = "" }) {
                    waiting = true
                    scope.launch {
                        try {
                            val r = device.execute(h.id, cmd)
                            result = "Exit ${r.exit} · " + r.output.take(300)
                            reload++
                        } catch (e: Exception) {
                            result = e.message ?: "Failed"
                        } finally {
                            waiting = false
                        }
                    }
                }
            }
        }
    }
}
