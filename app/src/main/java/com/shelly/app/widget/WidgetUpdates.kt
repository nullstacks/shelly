package com.shelly.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import com.shelly.app.data.ShellRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.*

internal enum class WidgetKind(val receiver: Class<out GlanceAppWidgetReceiver>, val widget: () -> GlanceAppWidget) {
    Hosts(HostsWidgetReceiver::class.java, ::HostsWidget),
    Health(HealthWidgetReceiver::class.java, ::HealthWidget),
    Sessions(SessionsWidgetReceiver::class.java, ::SessionsWidget);

    fun ids(context: Context): IntArray = runCatching {
        AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, receiver))
    }.getOrNull() ?: IntArray(0)
}

internal data class OpenShell(val id: String, val hostId: String, val title: String, val connected: Boolean, val connecting: Boolean)

/** Open shells live only in memory, so a restarted app never reports an old shell as connected. */
internal object OpenShells {
    private val shells = MutableStateFlow(emptyList<OpenShell>())
    val list = shells.asStateFlow()
    fun publish(value: List<OpenShell>) { shells.value = value }
}

internal object WidgetUpdates {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var watching: Job? = null

    /** A live Glance session keeps its composition, so widgets re-read their data whenever this changes. */
    val revision = MutableStateFlow(0)

    /** Follows the current repository. Restoring a backup replaces it, which replaces the watcher too. */
    @OptIn(FlowPreview::class)
    @Synchronized fun watch(context: Context, repo: ShellRepository) {
        val app = context.applicationContext
        watching?.cancel()
        watching = scope.launch {
            launch {
                repo.hosts.map { hosts -> hosts.mapTo(hashSetOf()) { it.id } }.distinctUntilChanged()
                    .collect { ids -> runCatching { HealthChecks.sync(app, ids) } }
            }
            merge(
                repo.hosts.map { },
                repo.settings.map { it.appearance to it.accent }.distinctUntilChanged().map { },
                OpenShells.list.map { }, requests,
            ).debounce(400).collect { redraw(app) }
        }
    }

    fun request() { requests.tryEmit(Unit) }

    suspend fun redraw(context: Context) {
        revision.update { it + 1 }
        for (kind in WidgetKind.entries) if (kind.ids(context).isNotEmpty()) {
            try {
                kind.widget().updateAll(context)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The launcher can remove a widget while it is being drawn.
            }
        }
    }
}
