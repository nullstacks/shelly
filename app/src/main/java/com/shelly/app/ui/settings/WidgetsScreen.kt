package com.shelly.app.ui.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.Host
import com.shelly.app.data.OsType
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import com.shelly.app.widget.*

@Composable
internal fun WidgetsScreen(back: () -> Unit) {
    val context = LocalContext.current
    val settings by ServiceLocator.repo.settings.collectAsStateWithLifecycle()
    val manager = remember { AppWidgetManager.getInstance(context) }
    val canPin = remember { manager?.isRequestPinAppWidgetSupported == true }
    ConstrainedContent(Modifier.statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                WorkspaceBack(back)
                Text("Widgets", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = PageGutter, end = PageGutter, top = 8.dp, bottom = LocalDockInset.current + 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                for (kind in WidgetKind.entries) Column(verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                    Column(Modifier.padding(horizontal = CardInset)) {
                        Text(kind.label, style = MaterialTheme.typography.titleMedium)
                        Text(kind.detail, color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
                    }
                    WidgetPreview(kind, WidgetColors.from(context, settings), settings.appearance + settings.accent)
                    if (canPin) ShellySecondaryButton({
                        manager.requestPinAppWidget(ComponentName(context, kind.receiver), null, null)
                    }, Modifier.fillMaxWidth()) { Text("Add ${kind.label} to home screen") }
                }
                Text((if (canPin) "" else "To add one, touch and hold an empty area of your home screen, then choose Widgets. ") +
                    "Widgets show host names, addresses and readings even while Shelly is locked. Opening anything from a widget still needs your unlock.",
                    Modifier.padding(horizontal = CardInset), color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private val WidgetKind.label get() = when (this) {
    WidgetKind.Hosts -> "Hosts"
    WidgetKind.Health -> "Server health"
    WidgetKind.Sessions -> "Open sessions"
}

private val WidgetKind.detail get() = when (this) {
    WidgetKind.Hosts -> "Open a shell or Files on a saved host."
    WidgetKind.Health -> "CPU, memory and disk for one server."
    WidgetKind.Sessions -> "Return to a shell that is still open."
}

/** The real widget drawn with sample data. It ignores touches. */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
@Composable
private fun WidgetPreview(kind: WidgetKind, colors: WidgetColors, key: String) {
    BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        val context = LocalContext.current
        val size = DpSize(maxWidth, 152.dp)
        val views by produceState<RemoteViews?>(null, kind, key, size) {
            value = GlanceRemoteViews().compose(context, size) { WidgetSample(kind, colors) }.remoteViews
        }
        AndroidView(::PreviewFrame, Modifier.fillMaxWidth().height(size.height)) { frame ->
            val next = views
            if (next != null && frame.shown !== next) {
                frame.shown = next
                frame.removeAllViews()
                frame.addView(next.apply(context, frame))
            }
        }
    }
}

private class PreviewFrame(context: Context) : FrameLayout(context) {
    var shown: RemoteViews? = null
    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }
    override fun onInterceptTouchEvent(event: MotionEvent) = true
}

@Composable
internal fun WidgetSample(kind: WidgetKind, colors: WidgetColors) = when (kind) {
    WidgetKind.Hosts -> HostsContent(HostsData(colors, SampleHosts))
    WidgetKind.Health -> HealthContent(HealthData(colors, SampleHosts.first(), HealthState(SampleReadings)))
    WidgetKind.Sessions -> SessionsContent(SessionsData(colors, listOf(
        OpenShell("b", "2", "logs", connected = false, connecting = true),
        OpenShell("a", "1", "deploy", connected = true, connecting = false)), SampleHosts.associate { it.id to it.label }))
}

internal val SampleHosts = listOf(
    Host("1", "Web server", "web.example.org", username = "deploy", os = OsType.UBUNTU, favorite = true),
    Host("2", "Database", "db.example.org", username = "admin", os = OsType.DEBIAN),
)

internal val SampleReadings = listOf(18, 22, 31, 27, 44, 52, 38, 29, 24, 35, 61, 48, 33, 28, 26, 39, 42)
    .mapIndexed { index, cpu -> HealthSample(System.currentTimeMillis() - (16 - index) * 60_000L, cpu, 63, 78, "5.0 / 8.0 GiB", "78G / 100G") }
