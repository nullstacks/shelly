package com.shelly.app.widget

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.unit.ColorProvider
import com.shelly.app.R
import com.shelly.app.data.Host
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.theme.CardIcon
import com.shelly.app.ui.theme.CardInset
import com.shelly.app.ui.theme.ItemGap
import java.time.Instant
import java.time.ZoneId

internal data class HostsData(
    val colors: WidgetColors, val hosts: List<Host>, val config: WidgetConfig = WidgetConfig(),
    val anyHosts: Boolean = hosts.isNotEmpty(), val widget: Int = 0,
)

internal data class HealthData(
    val colors: WidgetColors, val host: Host?, val state: HealthState = HealthState(), val checking: Boolean = false,
    val config: WidgetConfig = WidgetConfig(), val anyHosts: Boolean = host != null, val widget: Int = 0,
)

/** [hosts] maps a host ID to its name. */
internal data class SessionsData(val colors: WidgetColors, val shells: List<OpenShell>, val hosts: Map<String, String> = emptyMap())

private fun open(context: Context, place: WidgetPlace, id: String = ""): Action =
    actionStartActivity(WidgetLaunchActivity.intent(context, place, id))

private fun setup(context: Context, widget: Int): Action = actionStartActivity(WidgetSetupActivity.intent(context, widget))

/** Room for two lines of text, or one when text is very large. */
@Composable private fun rowHeight(): Dp = (56 * fontScale().coerceAtMost(1.4f)).dp
@Composable private fun twoLines(): Boolean = fontScale() <= 1.4f

// region Hosts

@Composable
internal fun HostsContent(data: HostsData) {
    val context = LocalContext.current
    val size = LocalSize.current
    val missing = data.config.scope == HostScope.One && data.hosts.isEmpty()
    val message = when {
        !data.anyHosts -> Triple("Add a host", "Your saved servers appear here.", open(context, WidgetPlace.NewHost))
        missing -> Triple(if (data.config.hostId == null) "Choose a host" else "Host removed", "Tap to choose another host.", setup(context, data.widget))
        data.hosts.isEmpty() -> Triple("No pinned hosts", "Pin a host in Shelly to see it here.", open(context, WidgetPlace.Home))
        else -> null
    }
    if (message != null) return WidgetFrame(data.colors, message.third) {
        WidgetMessage(message.first, size.height, R.drawable.shelly_home, message.second)
    }
    when {
        size.width < WideFrom -> {
            val host = data.hosts.first()
            WidgetFrame(data.colors, open(context, WidgetPlace.Host, host.id)) { HostTile(host) }
        }
        size.height < TallFrom -> WidgetFrame(data.colors) {
            val count = ((size.height - 16.dp) / rowHeight()).toInt().coerceIn(1, 2)
            Column(GlanceModifier.fillMaxSize().padding(vertical = 8.dp), Alignment.CenterVertically) {
                data.hosts.take(count).forEach { HostLine(it, GlanceModifier.fillMaxWidth().defaultWeight()) }
            }
        }
        else -> WidgetFrame(data.colors) {
            Column(GlanceModifier.fillMaxSize().padding(top = 4.dp, bottom = 8.dp)) {
                WidgetHeader(if (data.config.scope == HostScope.Pinned) "Pinned hosts" else "Hosts") {
                    WidgetIconAction(WidgetArt.icon(context, ShellIcons.Add), "New host", open(context, WidgetPlace.NewHost))
                }
                val height = rowHeight()
                LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    items(data.hosts.take(ListLimit)) { HostLine(it, GlanceModifier.fillMaxWidth().height(height)) }
                }
            }
        }
    }
}

@Composable
private fun HostTile(host: Host) {
    val roomy = LocalSize.current.height >= 140.dp
    val art = if (roomy) 44.dp else 32.dp
    Column(GlanceModifier.fillMaxSize().padding(CardInset), Alignment.CenterVertically) {
        Image(WidgetArt.system(LocalContext.current, host.displayOs, art), null, GlanceModifier.size(art))
        Spacer(GlanceModifier.height(if (roomy) 8.dp else 4.dp))
        WidgetText(host.label, strong = true)
        if (roomy && twoLines()) WidgetText("${host.username}@${host.address}", size = 13.sp, color = widgetColors.soft)
    }
}

@Composable
private fun HostLine(host: Host, modifier: GlanceModifier) {
    val context = LocalContext.current
    Row(modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(GlanceModifier.defaultWeight().fillMaxHeight().clickable(open(context, WidgetPlace.Host, host.id)).padding(start = CardInset),
            verticalAlignment = Alignment.CenterVertically) {
            Image(WidgetArt.system(context, host.displayOs, CardIcon), null, GlanceModifier.size(CardIcon))
            Spacer(GlanceModifier.width(ItemGap))
            Column(GlanceModifier.defaultWeight()) {
                WidgetText(host.label, strong = true)
                if (twoLines()) WidgetText("${host.username}@${host.address}", size = 13.sp, color = widgetColors.soft)
            }
        }
        WidgetIconAction(WidgetArt.icon(context, ShellIcons.FolderOpen), "Files on ${host.label}", open(context, WidgetPlace.Files, host.id))
    }
}

// endregion

// region Server health

internal enum class HealthLevel { Normal, High, Critical }

internal fun healthLevel(percent: Int) = when {
    percent >= 90 -> HealthLevel.Critical
    percent >= 75 -> HealthLevel.High
    else -> HealthLevel.Normal
}

/** A clock time stays true for as long as the widget does. "2 min ago" would not. */
internal fun readingTime(context: Context, at: Long): String =
    if (day(at) == day(System.currentTimeMillis())) DateFormat.getTimeFormat(context).format(at)
    else DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR)

private fun day(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

internal fun healthNote(context: Context, data: HealthData): String {
    val time = data.state.latest?.let { readingTime(context, it.at) }
    return when {
        data.checking -> "Checking…"
        data.state.problem != null -> listOfNotNull(data.state.problem.label, time).joinToString(" · ")
        time != null -> time
        else -> "No reading yet"
    }
}

@Composable
internal fun HealthContent(data: HealthData) {
    val context = LocalContext.current
    val size = LocalSize.current
    val host = data.host
    if (host == null) {
        val (title, action) = when {
            !data.anyHosts -> "Add a host" to open(context, WidgetPlace.NewHost)
            data.config.hostId == null -> "Choose a server" to setup(context, data.widget)
            else -> "Host removed" to setup(context, data.widget)
        }
        return WidgetFrame(data.colors, action) { WidgetMessage(title, size.height, R.drawable.shelly_monitor) }
    }
    val refresh = actionRunCallback<RefreshHealth>(actionParametersOf(RefreshHealth.Host to host.id))
    val latest = data.state.latest
    if (latest == null) return WidgetFrame(data.colors, refresh) {
        val scale = fontScale()
        val lines = ((size.height - 32.dp - 36.dp) / (18.dp * scale)).toInt()
        val title = when {
            data.checking -> "Checking…"
            data.state.problem != null -> data.state.problem.label
            lines >= 2 -> "Tap refresh for a first reading"
            else -> "Tap to check"
        }
        Column(GlanceModifier.fillMaxSize().padding(CardInset), Alignment.CenterVertically, Alignment.CenterHorizontally) {
            Image(WidgetArt.icon(context, ShellIcons.Refresh, 28.dp), "Refresh ${host.label}", GlanceModifier.size(28.dp),
                colorFilter = ColorFilter.tint(widgetColors.accent))
            Spacer(GlanceModifier.height(8.dp))
            if (lines >= 4) WidgetText(host.label, strong = true, center = true)
            WidgetText(title, size = 13.sp, color = widgetColors.soft, center = true, lines = lines.coerceIn(1, 2))
        }
    }
    WidgetFrame(data.colors, open(context, WidgetPlace.Monitor, host.id)) {
        val button: @Composable () -> Unit = {
            WidgetIconAction(WidgetArt.icon(context, ShellIcons.Refresh), "Refresh ${host.label}", refresh)
        }
        val note = healthNote(context, data)
        val noteColor = if (data.state.problem != null && !data.checking) widgetColors.amber else widgetColors.soft
        val scale = fontScale()
        if (size.width < WideFrom) {
            // Too narrow for "problem · time" on one line. The name gives way to the problem when text is very large.
            val problem = data.state.problem?.takeIf { !data.checking }
            Column(GlanceModifier.fillMaxSize().padding(top = 12.dp, bottom = 8.dp), Alignment.CenterVertically, Alignment.CenterHorizontally) {
                // At the smallest size the name needs the room more than a second button. Opening Monitor also refreshes.
                val refreshable = size.width >= 130.dp
                val footer = maxOf(if (refreshable) 48.dp else 0.dp, (if (!twoLines()) 20.dp else if (problem != null) 56.dp else 38.dp) * scale)
                val ring = minOf(size.width - 32.dp, size.height - 28.dp - footer).coerceIn(38.dp, 132.dp)
                Ring("CPU", latest.cpu, ring, inside = ring >= 72.dp)
                Spacer(GlanceModifier.defaultWeight())
                Row(GlanceModifier.fillMaxWidth().padding(start = if (refreshable) CardInset else 12.dp, end = if (refreshable) 4.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) {
                        if (twoLines()) {
                            WidgetText(host.label, size = 14.sp, strong = true)
                            WidgetText(problem?.short ?: note, size = 12.sp, color = noteColor)
                            if (problem != null) WidgetText(readingTime(context, latest.at), size = 12.sp, color = widgetColors.soft)
                        } else WidgetText(problem?.short ?: host.label, size = 14.sp, color = if (problem != null) noteColor else widgetColors.text)
                    }
                    if (refreshable) button()
                }
            }
            return@WidgetFrame
        }
        val rings = listOf(Triple("CPU", latest.cpu as Int?, ""), Triple("Memory", latest.memory, latest.memoryDetail),
            Triple("Disk", latest.disk, latest.diskDetail))
        val short = size.height < 150.dp
        if (short) Row(GlanceModifier.fillMaxSize().padding(start = CardInset, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight()) {
                // One row high, so text stops growing at 140% to keep every label readable.
                val fit = (1.4f / scale).coerceAtMost(1f)
                WidgetText("${host.label} · $note", size = (13 * fit).sp, color = noteColor)
                Spacer(GlanceModifier.height(4.dp))
                val ring = (size.height - 20.dp - 36.dp * scale * fit).coerceIn(32.dp, 64.dp)
                RingRow(rings, ring, details = false, fit)
            }
            button()
            return@Row
        } else Column(GlanceModifier.fillMaxSize().padding(top = 4.dp, bottom = 12.dp)) {
            WidgetHeader(host.label, note, noteColor) { button() }
            val tall = size.height >= TallFrom
            val room = if (tall) (size.height - 64.dp) * .5f else size.height - 64.dp
            val each = (size.width - 32.dp) / 3 - 8.dp
            val ring = minOf(room - 20.dp * scale - (if (tall) 18.dp * scale else 0.dp), each).coerceIn(36.dp, 96.dp)
            Box(GlanceModifier.fillMaxWidth().padding(horizontal = CardInset)) { RingRow(rings, ring, details = tall && twoLines()) }
            if (tall) {
                Spacer(GlanceModifier.height(ItemGap))
                val used = 64.dp + ring + 38.dp * scale + ItemGap + 24.dp * scale
                val width = size.width - 32.dp
                val height = (size.height - used).coerceIn(28.dp, 220.dp)
                Column(GlanceModifier.fillMaxWidth().padding(horizontal = CardInset)) {
                    val values = data.state.samples.map { it.cpu }
                    WidgetText("CPU history", size = 12.sp, color = widgetColors.soft)
                    Spacer(GlanceModifier.height(4.dp))
                    Box(GlanceModifier.fillMaxWidth().height(height).semantics {
                        contentDescription = "CPU history, ${values.size} readings, from ${values.min()}% to ${values.max()}%"
                    }) {
                        val fill = GlanceModifier.fillMaxSize()
                        Image(WidgetArt.bars(context, values, HealthLog.Limit, width, height, true), null, fill,
                            ContentScale.FillBounds, ColorFilter.tint(widgetColors.raised))
                        Image(WidgetArt.bars(context, values, HealthLog.Limit, width, height, false), null, fill,
                            ContentScale.FillBounds, ColorFilter.tint(widgetColors.accent))
                    }
                }
            }
        }
    }
}

@Composable
private fun RingRow(rings: List<Triple<String, Int?, String>>, size: Dp, details: Boolean, fit: Float = 1f) {
    Row(GlanceModifier.fillMaxWidth()) {
        rings.forEach { (name, percent, detail) ->
            Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Ring(name, percent, size)
                WidgetText(name, size = (12 * fit).sp, color = widgetColors.soft, center = true)
                if (details) WidgetText(detail, size = 11.sp, color = widgetColors.soft, center = true)
            }
        }
    }
}

@Composable
private fun Ring(name: String, percent: Int?, size: Dp, inside: Boolean = false) {
    val context = LocalContext.current
    val color = when (healthLevel(percent ?: 0)) {
        HealthLevel.Normal -> widgetColors.accent
        HealthLevel.High -> widgetColors.amber
        HealthLevel.Critical -> widgetColors.danger
    }
    Box(GlanceModifier.size(size).semantics { contentDescription = if (percent == null) "$name unavailable" else "$name $percent%" },
        contentAlignment = Alignment.Center) {
        val fill = GlanceModifier.fillMaxSize()
        Image(WidgetArt.ring(context, 100, size), null, fill, colorFilter = ColorFilter.tint(widgetColors.raised))
        if (percent != null) Image(WidgetArt.ring(context, percent, size), null, fill, colorFilter = ColorFilter.tint(color))
        // Sized from the ring, so large text settings cannot push the number over its edge.
        val number = size.value * (if (percent == 100) .22f else .26f) / context.resources.configuration.fontScale
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            WidgetText(if (percent == null) "–" else "$percent%", size = number.sp, strong = true, center = true)
            if (inside) WidgetText(name, size = (size.value * .13f / context.resources.configuration.fontScale).sp,
                color = widgetColors.soft, center = true)
        }
    }
}

// endregion

// region Open sessions

private val OpenShell.statusLabel get() = if (connected) "Connected" else if (connecting) "Connecting" else "Disconnected"

@Composable
private fun OpenShell.statusColor(): ColorProvider =
    if (connected) widgetColors.online else if (connecting) widgetColors.amber else widgetColors.offline

@Composable
internal fun SessionsContent(data: SessionsData) {
    val context = LocalContext.current
    val size = LocalSize.current
    val shells = data.shells.asReversed()
    if (shells.isEmpty()) return WidgetFrame(data.colors, open(context, WidgetPlace.Home)) {
        WidgetMessage("No open shells", size.height, R.drawable.shelly_sessions, "Tap to choose a host.")
    }
    when {
        size.width < WideFrom -> WidgetFrame(data.colors, open(context, WidgetPlace.Session, shells.first().id)) {
            val shell = shells.first()
            val roomy = size.height >= 140.dp
            Column(GlanceModifier.fillMaxSize().padding(CardInset), Alignment.CenterVertically) {
                WidgetText("${shells.size}", size = ((if (roomy) 34 else 24) / fontScale()).sp, strong = true)
                if (roomy && twoLines()) WidgetText(if (shells.size == 1) "open shell" else "open shells", size = 13.sp, color = widgetColors.soft)
                Spacer(GlanceModifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(shell)
                    Spacer(GlanceModifier.width(8.dp))
                    WidgetText(shell.name(data), GlanceModifier.defaultWeight(), size = 14.sp, strong = true)
                }
            }
        }
        size.height < TallFrom -> WidgetFrame(data.colors) {
            val count = ((size.height - 16.dp) / rowHeight()).toInt().coerceIn(1, 2)
            Column(GlanceModifier.fillMaxSize().padding(vertical = 8.dp), Alignment.CenterVertically) {
                shells.take(count).forEach { ShellLine(it, data, GlanceModifier.fillMaxWidth().defaultWeight()) }
            }
        }
        else -> WidgetFrame(data.colors) {
            Column(GlanceModifier.fillMaxSize().padding(top = 4.dp, bottom = 8.dp)) {
                WidgetHeader("Open sessions") {
                    WidgetText("${shells.size}", GlanceModifier.padding(end = ItemGap), color = widgetColors.soft)
                }
                val height = rowHeight()
                LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    items(shells.take(ListLimit)) { ShellLine(it, data, GlanceModifier.fillMaxWidth().height(height)) }
                }
            }
        }
    }
}

private fun OpenShell.name(data: SessionsData) = title.ifBlank { data.hosts[hostId] ?: "Shell" }

@Composable
private fun ShellLine(shell: OpenShell, data: SessionsData, modifier: GlanceModifier) {
    val context = LocalContext.current
    val name = shell.name(data)
    val host = data.hosts[shell.hostId]?.takeIf { it != name }
    Row(modifier.clickable(open(context, WidgetPlace.Session, shell.id)).padding(horizontal = CardInset),
        verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.size(CardIcon).background(ImageProvider(R.drawable.widget_tile), colorFilter = ColorFilter.tint(widgetColors.accentSurface)),
            contentAlignment = Alignment.Center) {
            Image(WidgetArt.icon(context, ShellIcons.Terminal), null, GlanceModifier.size(22.dp), colorFilter = ColorFilter.tint(widgetColors.accent))
        }
        Spacer(GlanceModifier.width(ItemGap))
        Column(GlanceModifier.defaultWeight()) {
            WidgetText(name, strong = true)
            if (twoLines()) WidgetText(listOfNotNull(shell.statusLabel, host).joinToString(" · "), size = 13.sp, color = widgetColors.soft)
        }
        Spacer(GlanceModifier.width(ItemGap))
        StatusDot(shell, if (twoLines()) null else shell.statusLabel)
    }
}

@Composable
private fun StatusDot(shell: OpenShell, label: String? = shell.statusLabel) = Image(ImageProvider(R.drawable.widget_dot), label,
    GlanceModifier.size(10.dp), colorFilter = ColorFilter.tint(shell.statusColor()))

// endregion

@Composable
private fun WidgetHeader(title: String, note: String? = null, noteColor: ColorProvider = widgetColors.soft, action: @Composable () -> Unit) {
    Row(GlanceModifier.fillMaxWidth().height(48.dp).padding(start = CardInset, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight()) {
            WidgetText(title, size = 16.sp, strong = true)
            if (note != null && twoLines()) WidgetText(note, size = 12.sp, color = noteColor)
        }
        action()
    }
}

/** Launchers cap how much one widget may send. */
private const val ListLimit = 40
