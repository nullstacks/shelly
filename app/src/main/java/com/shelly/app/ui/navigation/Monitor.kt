package com.shelly.app.ui.navigation

import com.shelly.app.ui.components.HostSelector
import com.shelly.app.ui.design.ShellyConfirmation

import com.shelly.app.ui.components.Pose
import androidx.compose.runtime.*
import com.shelly.app.data.*
import com.shelly.app.ui.components.LocalWorkspace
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
echo "· Host"; uname -n; uname -sr; uname -m
echo "· Clock"; cat /proc/uptime; cat /proc/loadavg
echo "· Process count"; ls -d /proc/[0-9]* 2>/dev/null | wc -l
echo "· Physical cores"; lscpu -p=CORE,SOCKET 2>/dev/null | grep -v '^#' | sort -u | wc -l
echo "· Root disk (KiB)"; df -kP / | tail -n 1
echo "· Services running and failed"; systemctl list-units --type=service --all --no-pager --no-legend 2>/dev/null | sed 's/^[^a-zA-Z0-9]*//' | awk '$3=="failed"{f++} $4=="running"{r++} END{if(NR) print r+0, f+0}'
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
        val f = line.trim().split(Whitespace)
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

internal data class NetworkRate(val received: Long, val sent: Long)
internal data class HealthDelta(val cpu: Float, val text: String, val network: NetworkRate? = null, val cores: List<Float> = emptyList())

internal fun healthDelta(old: String, raw: String, seconds: Long): HealthDelta {
    var network: NetworkRate? = null
    val prev = counters(old)
    var cpu = 0f
    val cores = mutableListOf<Float>()
    val lines =
        counters(raw).mapNotNull { (key, pair) ->
            val last = prev[key] ?: return@mapNotNull null
            val a = pair.first - last.first
            val b = pair.second - last.second
            if (a < 0 || b < 0) return@mapNotNull null
            if (key.startsWith("Net ") && key != "Net lo:") {
                network = NetworkRate((network?.received ?: 0L) + a / seconds, (network?.sent ?: 0L) + b / seconds)
            }
            if (key.startsWith("cpu")) {
                val n = cpuPercent(a, b)
                if (key == "cpu") cpu = n else cores += n
                "$key  ${n.toInt()}%"
            } else "$key  ↓ ${(a/seconds).readableSize()}/s   ↑ ${(b/seconds).readableSize()}/s"
        }
    return HealthDelta(cpu, lines.joinToString("\n"), network, cores)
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
    if (hosts.isEmpty()) {
        Page("Monitor") {
            com.shelly.app.ui.components.WorkspaceStart(
                Pose.Monitor,
                "Monitor a server",
                "Add a Linux host to see live resource usage, inspect services and read logs over SSH.",
                "Add a host",
                newHost,
            )
        }
        return
    }
    var host by remember { mutableStateOf(hosts.firstOrNull()?.id) }
    val h = hosts.find { it.id == host }
    if (h == null) {
        Page("Monitor") { HostSelector(hosts, null) { host = it.id } }
        return
    }
    key(h.id, h.endpoint) { SelectedMonitor(hosts, h, { host = it.id }, ask) }
}

@Composable
private fun SelectedMonitor(
    hosts: List<Host>,
    h: Host,
    select: (Host) -> Unit,
    ask: ((String, String) -> Unit)?,
) {
    val host = h.id
    var mode by remember(host) { mutableStateOf("Health") }
    var target by remember(host) { mutableStateOf("") }
    var order by remember { mutableStateOf("CPU") }
    val defaults = LocalWorkspace.current
    var paused by remember { mutableStateOf(defaults.startPaused) }
    var interval by remember { mutableIntStateOf(defaults.refreshSeconds) }
    var reload by remember { mutableIntStateOf(0) }
    var output by remember(host, h.endpoint, mode, target) { mutableStateOf("") }
    var warning by remember(host, h.endpoint, mode, target) { mutableStateOf("") }
    var action by remember(host, h.endpoint, mode) { mutableStateOf("") }
    var result by remember(host, h.endpoint, mode) { mutableStateOf("") }
    var waiting by remember(host) { mutableStateOf(false) }
    var refreshing by remember(host, h.endpoint, mode, target) { mutableStateOf(false) }
    var failed by remember(host, h.endpoint, mode) { mutableStateOf(false) }
    var oneShot by remember(host, h.endpoint, mode, target) { mutableStateOf(false) }
    var health by remember(host, h.endpoint, mode) { mutableStateOf<HealthReading?>(null) }
    var cores by remember(host, h.endpoint, mode) { mutableStateOf(emptyList<Float>()) }
    val historyKey = "$host\n${h.endpoint}"
    // Manual, paused refreshes also need the preceding counters for a meaningful CPU delta.
    var previous by remember(host, h.endpoint, mode) { mutableStateOf("") }
    var time by remember(host, h.endpoint, mode) { mutableLongStateOf(0L) }
    var stamp by remember(host, h.endpoint, mode, target) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val state by owner.lifecycle.currentStateFlow.collectAsState()
    LaunchedEffect(host, mode, target, order, paused, interval, reload, state, h.endpoint) {
        if ((paused && !oneShot) || !state.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            refreshing = false
            return@LaunchedEffect
        }
        oneShot = false
        refreshing = true
        warning = ""
        var connection: ConnectionChain? = null
        try {
            val chain =
                device.ssh.connect(h.id, com.shelly.app.di.ServiceLocator.hostTrust::confirm, h.endpoint)
            connection = chain
            var identify = true
            while (isActive) {
                refreshing = true
                val data = chain.execute(monitorQuery(mode, target, order))
                if (identify) {
                    device.detector.request(h, chain.session)
                    identify = false
                }
                ensureActive()
                val now = android.os.SystemClock.elapsedRealtime()
                val (cpu, delta, rate, perCore) =
                    if (mode == "Health")
                        healthDelta(previous, data.output, ((now - time) / 1000).coerceAtLeast(1))
                    else HealthDelta(0f, "")
                val sampled = mode == "Health" && data.exit == 0 && delta.startsWith("cpu  ")
                if (mode == "Health") {
                    val parsed = parseHealth(data.output)
                    health = parsed
                    cores = perCore
                    if (data.exit == 0)
                        healthHistory[historyKey] =
                            healthHistory[historyKey].orEmpty().record(
                                HealthSample(
                                    System.currentTimeMillis(), cpu.takeIf { sampled },
                                    parsed.memory?.percent, parsed.disk?.percent, rate))
                }
                output =
                    if (mode == "Health")
                        data.output.substringBefore("· CPU counters") +
                            "\n" +
                            delta.ifEmpty { "Sampling CPU, network and disk…" }
                    else data.output
                if (mode == "Health" && data.exit == 0) {
                    previous = data.output
                    time = now
                }
                stamp =
                    java.time.LocalTime.now()
                        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))
                if (sampled) lastHealth[h.id] = "CPU ${cpu.toInt()}% · $stamp"
                warning =
                    if (data.exit == 0) ""
                    else "Unavailable or permission denied · exit ${data.exit}"
                refreshing = false
                if (data.exit != 0 || paused) break
                delay(interval * 1000L)
            }
        } catch (e: Exception) {
            ensureActive()
            warning = e.message ?: "Refresh failed"
            refreshing = false
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { connection?.close() }
        }
    }
    fun refresh() {
        oneShot = paused
        reload++
    }

    MonitorView(
        hosts = hosts,
        host = h,
        mode = mode,
        target = target,
        reading =
            MonitorReading(output, stamp, warning, paused, refreshing, interval, order,
                health, cores, healthHistory[historyKey].orEmpty()),
        selectHost = select,
        changeMode = { section, item ->
            mode = section
            target = item
        },
        togglePause = { paused = !paused },
        changeInterval = { interval = it },
        refresh = ::refresh,
        changeOrder = { order = it },
        review = if (ask == null) null else { text -> ask(h.id, text.takeLast(12000)) },
        waiting = waiting,
        result = result,
        failed = failed,
        request = { action = it },
    )
    if (!defaults.readOnlyMonitor && action.isNotEmpty()) {
        val cmd = action
        ShellyConfirmation("Run on ${h.label}?", h.endpoint + "\n" + cmd, { action = "" }) {
            waiting = true
            result = ""
            scope.launch {
                try {
                    val r = device.execute(h.id, cmd)
                    failed = r.exit != 0
                    result =
                        "Exit ${r.exit} · " +
                            r.output.take(300).ifBlank {
                                if (failed) "Command failed" else "Command completed"
                            }
                    if (!paused) reload++
                } catch (e: Exception) {
                    ensureActive()
                    failed = true
                    result = e.message ?: "Command failed"
                } finally {
                    waiting = false
                }
            }
        }
    }
}
