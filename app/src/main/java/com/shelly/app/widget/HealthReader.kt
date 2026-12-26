package com.shelly.app.widget

import android.content.Context
import android.os.Build
import androidx.work.*
import com.shelly.app.data.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.navigation.healthDelta
import com.shelly.app.ui.navigation.probe
import com.shelly.app.ui.navigation.resources
import com.shelly.app.ui.terminal.networkError
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal data class HealthSample(
    val at: Long, val cpu: Int, val memory: Int?, val disk: Int?, val memoryDetail: String = "", val diskDetail: String = "",
)

internal enum class HealthProblem(val label: String, val short: String = label) {
    SignIn("Needs sign-in"), Offline("Couldn't connect", "Can't connect"), Unsupported("No Linux readings", "Not supported")
}

internal data class HealthState(val samples: List<HealthSample> = emptyList(), val problem: HealthProblem? = null) {
    val latest get() = samples.lastOrNull()
}

internal fun healthSample(cpu: Float, output: String, at: Long): HealthSample {
    val usage = resources(output).associateBy { it.name }
    val memory = usage["Memory"]
    val disk = usage["Root disk"]
    return HealthSample(at, cpu.toInt(), memory?.percent, disk?.percent, memory?.detail.orEmpty(), disk?.detail.orEmpty())
}

/** The last readings for each host, encrypted with the other saved notes and left out of backups. */
internal object HealthLog {
    const val Limit = 24
    private const val MonitorGap = 60_000L
    private val monitorAt = ConcurrentHashMap<String, Long>()
    private fun key(host: String) = "widget.health.$host"

    fun read(host: String): HealthState = runCatching { decode(storage.note(key(host))) }.getOrDefault(HealthState())

    @Synchronized fun add(host: String, sample: HealthSample) {
        // A check can finish after its host was deleted.
        if (ServiceLocator.repo.host(host) == null) return
        write(host, HealthState((read(host).samples + sample).takeLast(Limit)))
    }

    @Synchronized fun fail(host: String, problem: HealthProblem) {
        if (ServiceLocator.repo.host(host) != null) write(host, read(host).copy(problem = problem))
    }

    /** Monitor refreshes every few seconds. Keep at most one of its readings a minute. */
    suspend fun fromMonitor(host: String, cpu: Float, output: String, now: Long = System.currentTimeMillis()): Boolean {
        if (now - (monitorAt[host] ?: 0L) < MonitorGap) return false
        monitorAt[host] = now
        withContext(Dispatchers.IO) { runCatching { add(host, healthSample(cpu, output, now)) } }
        WidgetUpdates.request()
        return true
    }

    private fun write(host: String, state: HealthState) = storage.note(key(host), encode(state))

    internal fun encode(state: HealthState): String = JSONObject().put("problem", state.problem?.name.orEmpty())
        .put("samples", JSONArray(state.samples.map {
            JSONObject().put("at", it.at).put("cpu", it.cpu).put("memory", it.memory ?: -1).put("disk", it.disk ?: -1)
                .put("memoryDetail", it.memoryDetail).put("diskDetail", it.diskDetail)
        })).toString()

    internal fun decode(text: String): HealthState {
        if (text.isEmpty()) return HealthState()
        val json = JSONObject(text)
        val list = json.getJSONArray("samples")
        return HealthState(List(list.length()) { index ->
            val item = list.getJSONObject(index)
            HealthSample(item.getLong("at"), item.getInt("cpu"), item.getInt("memory").takeIf { it >= 0 },
                item.getInt("disk").takeIf { it >= 0 }, item.optString("memoryDetail"), item.optString("diskDetail"))
        }, HealthProblem.entries.firstOrNull { it.name == json.optString("problem") })
    }
}

private class UnsupportedServer : Exception("The server did not return Linux readings.")

/** Two samples are needed because CPU use is the change between counters. Nothing here can show a prompt. */
private suspend fun readHealth(host: Host): HealthSample = withTimeout(40_000) {
    withContext(Unattended) {
        val chain = device.ssh.connect(host.id, { false }, host.endpoint)
        try {
            val first = chain.execute(probe)
            delay(1_500)
            val second = chain.execute(probe)
            val change = healthDelta(first.output, second.output, 2)
            if (!change.text.startsWith("cpu  ")) throw UnsupportedServer()
            healthSample(change.cpu, second.output, System.currentTimeMillis())
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { chain.close() }
        }
    }
}

internal fun healthProblem(error: Exception): HealthProblem {
    val messages = generateSequence<Throwable>(error) { it.cause }.mapNotNull { it.message?.lowercase() }.toList()
    return when {
        error is UnsupportedServer -> HealthProblem.Unsupported
        error is TimeoutCancellationException || networkError(error) -> HealthProblem.Offline
        messages.any { text -> SignInHints.any(text::contains) } -> HealthProblem.SignIn
        else -> HealthProblem.Offline
    }
}

private val SignInHints = listOf("auth fail", "auth cancel", "authentication", "too many auth", "fingerprint",
    "host key", "add a password", "select an ssh key", "the ssh key for")

class HealthWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(HostKey) ?: return Result.success()
        val opened = withContext(Dispatchers.IO) { runCatching { ServiceLocator.initialize(applicationContext) } }
        if (opened.isFailure) return Result.success()
        val host = ServiceLocator.repo.host(id) ?: return Result.success()
        // Repeating a refused sign-in can get this phone blocked by the server. Wait for the person to fix it.
        if (inputData.getBoolean(AutomaticKey, false) && HealthLog.read(id).problem == HealthProblem.SignIn) return Result.success()
        if (!HealthChecks.running.add(id)) return Result.success()
        try {
            WidgetUpdates.redraw(applicationContext)
            try {
                val sample = readHealth(host)
                withContext(Dispatchers.IO) { HealthLog.add(id, sample) }
            } catch (error: Exception) {
                if (error !is TimeoutCancellationException) currentCoroutineContext().ensureActive()
                withContext(Dispatchers.IO) { runCatching { HealthLog.fail(id, healthProblem(error)) } }
            }
        } finally {
            HealthChecks.running.remove(id)
            withContext(NonCancellable) { WidgetUpdates.redraw(applicationContext) }
        }
        return Result.success()
    }

    internal companion object {
        const val HostKey = "host"
        const val AutomaticKey = "automatic"
    }
}

internal object HealthChecks {
    val running: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    fun now(context: Context, host: String) {
        val request = OneTimeWorkRequestBuilder<HealthWorker>().setInputData(workDataOf(HealthWorker.HostKey to host))
        // Older versions would need a notification to expedite this.
        if (Build.VERSION.SDK_INT >= 31) request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        WorkManager.getInstance(context).enqueueUniqueWork("health-now-$host", ExistingWorkPolicy.KEEP, request.build())
    }

    /** The shortest interval any widget asks for wins. Hosts without a widget are not checked. */
    internal fun plan(configs: List<WidgetConfig>, hosts: Set<String>): Map<String, Int> =
        configs.filter { it.minutes > 0 && it.hostId in hosts }.groupBy { it.hostId!! }
            .mapValues { (_, list) -> list.minOf { it.minutes } }

    fun sync(context: Context, hosts: Set<String>) {
        val store = WidgetStore(context)
        val plan = plan(WidgetKind.Health.ids(context).map(store::config), hosts)
        val before = store.scheduled
        if (plan.isEmpty() && before.isEmpty()) return
        val work = WorkManager.getInstance(context)
        (before - plan.keys).forEach { work.cancelUniqueWork("health-$it") }
        plan.forEach { (host, minutes) ->
            val request = PeriodicWorkRequestBuilder<HealthWorker>(minutes.toLong(), TimeUnit.MINUTES)
                .setInputData(workDataOf(HealthWorker.HostKey to host, HealthWorker.AutomaticKey to true))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true).build()).build()
            work.enqueueUniquePeriodicWork("health-$host", ExistingPeriodicWorkPolicy.UPDATE, request)
        }
        store.scheduled = plan.keys
    }
}
