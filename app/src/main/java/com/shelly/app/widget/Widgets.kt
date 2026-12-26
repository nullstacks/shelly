package com.shelly.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.glance.GlanceId
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.provideContent
import com.shelly.app.data.AppSettings
import com.shelly.app.di.ServiceLocator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Loads off the main thread and again on every [WidgetUpdates.revision]. */
internal abstract class ShellyWidget<T : Any> : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    protected abstract fun load(context: Context, widget: Int): T
    @Composable protected abstract fun Content(data: T)

    private suspend fun read(context: Context, widget: Int): T? = withContext(Dispatchers.IO) {
        // Android Keystore can be unavailable for a moment after a restart. The next update tries again.
        runCatching { ServiceLocator.initialize(context); load(context, widget) }.getOrNull()
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext
        val widget = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val first = read(app, widget)
        provideContent {
            val data by remember { WidgetUpdates.revision.map { read(app, widget) } }.collectAsState(first)
            when (val value = data) {
                null -> WidgetFrame(WidgetColors.from(app, AppSettings())) { WidgetMessage("Open Shelly to load this widget", LocalSize.current.height) }
                else -> Content(value)
            }
        }
    }
}

internal class HostsWidget : ShellyWidget<HostsData>() {
    override fun load(context: Context, widget: Int): HostsData {
        val hosts = ServiceLocator.repo.hosts.value
        val config = WidgetStore(context).config(widget)
        return HostsData(WidgetColors.from(context, ServiceLocator.repo.settings.value), widgetHosts(hosts, config), config, hosts.isNotEmpty(), widget)
    }
    @Composable override fun Content(data: HostsData) = HostsContent(data)
}

internal class HealthWidget : ShellyWidget<HealthData>() {
    override fun load(context: Context, widget: Int): HealthData {
        val hosts = ServiceLocator.repo.hosts.value
        val config = WidgetStore(context).config(widget)
        val host = hosts.firstOrNull { it.id == config.hostId }
        return HealthData(WidgetColors.from(context, ServiceLocator.repo.settings.value), host,
            host?.let { HealthLog.read(it.id) } ?: HealthState(), host?.id in HealthChecks.running, config, hosts.isNotEmpty(), widget)
    }
    @Composable override fun Content(data: HealthData) = HealthContent(data)
}

internal class SessionsWidget : ShellyWidget<SessionsData>() {
    override fun load(context: Context, widget: Int) = SessionsData(
        WidgetColors.from(context, ServiceLocator.repo.settings.value), OpenShells.list.value,
        ServiceLocator.repo.hosts.value.associate { it.id to it.label })
    @Composable override fun Content(data: SessionsData) = SessionsContent(data)
}

class RefreshHealth : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        parameters[Host]?.let { HealthChecks.now(context.applicationContext, it) }
    }
    internal companion object { val Host = ActionParameters.Key<String>("host") }
}

abstract class ShellyWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        WidgetStore(context).run {
            remove(appWidgetIds)
            // Removing a widget can only stop checks, so the hosts already scheduled are enough here.
            HealthChecks.sync(context.applicationContext, scheduled)
        }
    }
}

class HostsWidgetReceiver : ShellyWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = HostsWidget() }
class HealthWidgetReceiver : ShellyWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = HealthWidget() }
class SessionsWidgetReceiver : ShellyWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = SessionsWidget() }
