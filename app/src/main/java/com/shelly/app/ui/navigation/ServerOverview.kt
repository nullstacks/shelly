package com.shelly.app.ui.navigation

import com.shelly.app.ui.design.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val TileBars = 30
private const val NeedsTwo = "Needs two readings"

@Composable
internal fun HealthTiles(health: HealthReading, history: List<HealthSample>) {
    val last = history.lastOrNull()
    val recent = remember(history) { history.takeLast(TileBars) }
    val network = last?.network
    val rate = network?.let { sizeParts(it.received + it.sent, precise = true) }
    fun usage(value: Capacity?) = value?.let { "${shortSize(it.used)} of ${shortSize(it.total)}" } ?: "Not reported"
    val tiles = listOf<@Composable (Modifier) -> Unit>(
        { Tile(ShellIcons.Memory, "CPU usage", last?.cpu?.short(), "%",
            if (last?.cpu == null) NeedsTwo
            else health.logicalCores?.let { if (it == 1) "1 logical core" else "$it logical cores" }.orEmpty(),
            recent.map { it.cpu }, it) },
        { Tile(ShellIcons.Ram, "Memory", health.memory?.percent?.short(), "%", usage(health.memory), recent.map { it.memory }, it) },
        { Tile(ShellIcons.Storage, "Disk usage", health.disk?.percent?.short(), "%", usage(health.disk), recent.map { it.disk }, it) },
        { Tile(ShellIcons.Traffic, "Network", rate?.first, rate?.second.orEmpty() + "/s",
            network?.let { "↓${shortSize(it.received).replace(" ", "")}/s ↑${shortSize(it.sent).replace(" ", "")}/s" } ?: NeedsTwo,
            recent.map { sample -> sample.network?.let { (it.received + it.sent).toFloat() } }, it) },
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 280.dp * LocalDensity.current.fontScale) 1 else 2
        Column(verticalArrangement = Arrangement.spacedBy(ListGap)) {
            for (row in tiles.chunked(columns))
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(ListGap)) {
                    for (tile in row) tile(Modifier.weight(1f).fillMaxHeight())
                }
        }
    }
}

@Composable
private fun Tile(
    icon: ImageVector, label: String, value: String?, unit: String, detail: String, bars: List<Float?>, modifier: Modifier,
) {
    val quiet = ShellColors.TextLo
    SurfaceCard(modifier.semantics(mergeDescendants = true) {}) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ListGap)) {
                ShellIcon(ShellIcons.compact(icon), null, Modifier.size(18.dp), quiet)
                Text(label, style = MaterialTheme.typography.labelLarge, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val percent = if (unit == "%") value?.toFloatOrNull() else null
            val shown = if (percent == null) value else animateFloatAsState(percent, tween(200), label = label).value.short()
            Text(
                buildAnnotatedString {
                    append(shown ?: "—")
                    if (value != null) withStyle(SpanStyle(color = quiet, fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                        fontWeight = FontWeight.Normal)) { append(" $unit") }
                },
                Modifier.padding(top = 6.dp), style = MaterialTheme.typography.headlineMedium, maxLines = 1,
            )
            Text(detail, style = MaterialTheme.typography.bodySmall, color = quiet)
            Spacer(Modifier.weight(1f).heightIn(min = ItemGap))
            MiniBars(bars)
        }
    }
}

/** The shape of recent readings, scaled to their own peak. The value above carries the number. */
@Composable
private fun MiniBars(values: List<Float?>) {
    val older = ShellColors.TextLo.copy(alpha = .35f)
    val newest = ShellColors.ChartCpu
    val latest = animateFloatAsState(values.lastOrNull() ?: 0f, tween(200), label = "Latest sample")
    Canvas(Modifier.fillMaxWidth().height(34.dp)) {
        val peak = values.maxOfOrNull { it ?: 0f }?.takeIf { it > 0f } ?: 1f
        val step = size.width / TileBars
        val width = step * .6f
        val floor = 2.5.dp.toPx()
        for (i in 0 until TileBars) {
            val value = values.getOrNull(values.size - TileBars + i)
            val amount = if (i == TileBars - 1 && value != null) latest.value else value ?: 0f
            val height = (amount / peak * size.height).coerceIn(floor, size.height)
            drawRoundRect(if (i == TileBars - 1 && value != null) newest else older,
                Offset(i * step + (step - width), size.height - height), Size(width, height), CornerRadius(width / 2))
        }
    }
}

private class Series(val name: String, val color: Color, val points: List<ChartPoint>)

private const val ChartMinutes = 5
private const val ChartWindow = ChartMinutes * 60_000L
private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")

@Composable
internal fun HistoryCard(history: List<HealthSample>, interval: Int) {
    var network by rememberSaveable { mutableStateOf(false) }
    val end = history.lastOrNull()?.time ?: 0L
    val palette = ShellColors
    val series = remember(history, network, palette) {
        val shown = history.filter { it.time >= end - ChartWindow }
        fun line(name: String, color: Color, value: (HealthSample) -> Float?) =
            Series(name, color, shown.mapNotNull { sample -> value(sample)?.let { ChartPoint(sample.time, it) } })
        if (network) listOf(
            line("Received", palette.ChartCpu) { it.network?.received?.toFloat() },
            line("Sent", palette.ChartMemory) { it.network?.sent?.toFloat() },
        ) else listOf(
            line("CPU", palette.ChartCpu) { it.cpu },
            line("Memory", palette.ChartMemory) { it.memory },
            line("Disk", palette.ChartDisk) { it.disk },
        )
    }
    fun label(value: Float) = if (network) shortSize(value.toLong()) + "/s" else value.short() + "%"
    SurfaceCard {
        Column(Modifier.padding(start = CardInset, end = CardInset, top = 4.dp, bottom = CardInset)) {
            val selection = rememberSelection(network)
            Row(Modifier.selectableGroup().slidingSelection(selection), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for ((title, isNetwork) in listOf("Resources" to false, "Network" to true)) {
                    val active = network == isNetwork
                    Box(Modifier.heightIn(min = 48.dp).selectable(active, role = Role.Tab) { network = isNetwork }
                        .padding(vertical = 6.dp).heightIn(min = 36.dp).selectionItem(selection, isNetwork).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center) {
                        Text(title, style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) palette.TextHi else palette.TextLo)
                    }
                }
            }
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(Modifier.padding(top = 4.dp, bottom = ItemGap), horizontalArrangement = Arrangement.spacedBy(CardInset)) {
                for (line in series) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(9.dp).background(line.color, RoundedCornerShape(3.dp)))
                    Text(line.name, style = MaterialTheme.typography.bodyMedium)
                }
            }
            // Powers of two keep quarter steps readable in KB and MB.
            val top = if (!network) 100f else {
                val peak = series.maxOf { line -> line.points.maxOfOrNull { it.value } ?: 0f }
                generateSequence(1024f) { it * 2 }.first { it >= peak }
            }
            HistoryChart(series, end - ChartWindow, ChartWindow, top, maxOf(15_000L, interval * 3_000L), ::label,
                "${if (network) "Network" else "Resource"} history, last $ChartMinutes minutes")
            HorizontalDivider(Modifier.padding(vertical = ItemGap), thickness = Dp.Hairline, color = palette.Outline)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                for (line in series) Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(line.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = line.color)
                    Stat("Avg", line.points.takeIf { it.isNotEmpty() }?.let { points -> label(points.map { it.value }.average().toFloat()) })
                    Stat("Peak", line.points.maxOfOrNull { it.value }?.let(::label))
                }
            }
        }
    }
}

@Composable
private fun Stat(name: String, value: String?) = Text(
    buildAnnotatedString {
        withStyle(SpanStyle(color = ShellColors.TextLo)) { append("$name ") }
        append(value ?: "—")
    }, style = MaterialTheme.typography.bodySmall)

@Composable
private fun HistoryChart(
    series: List<Series>, start: Long, window: Long, top: Float, gap: Long, label: (Float) -> String, description: String,
) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = ShellColors.TextLo, fontWeight = FontWeight.Normal)
    val grid = ShellColors.Outline
    val zone = ZoneId.systemDefault()
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val lines = remember(series, gap) { series.map { it.points.runs(gap) } }
    Canvas(Modifier.fillMaxWidth().height(150.dp * scale).testTag("health-history").semantics { contentDescription = description }) {
        val marks = (0..4).map { top * it / 4 to measurer.measure(label(top * it / 4), style) }
        val textHeight = marks.first().second.size.height
        val left = marks.maxOf { it.second.size.width } + 8.dp.toPx()
        val right = size.width - 4.dp.toPx()
        val upper = textHeight / 2f
        val lower = size.height - textHeight - 8.dp.toPx()
        fun y(value: Float) = lower - (lower - upper) * (value / top).coerceIn(0f, 1f)
        fun x(time: Long) = left + (right - left) * ((time - start).toFloat() / window).coerceIn(0f, 1f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
        for ((value, text) in marks) {
            drawText(text, topLeft = Offset(0f, y(value) - textHeight / 2f))
            drawLine(grid, Offset(left, y(value)), Offset(right, y(value)), 1f, pathEffect = dash)
        }
        if (start + window > 0) {
            val times = listOf(0f, .5f, 1f).map {
                it to measurer.measure(clock.format(Instant.ofEpochMilli(start + (window * it).toLong()).atZone(zone)), style)
            }
            val fits = times.sumOf { it.second.size.width } + 16.dp.toPx() < right - left
            for ((at, text) in times) if (at != .5f || fits) {
                val center = left + (right - left) * at - text.size.width * at
                drawText(text, topLeft = Offset(center, size.height - textHeight))
            }
        }
        lines.forEachIndexed { index, runs ->
            val color = series[index].color
            for (run in runs) {
                if (run.size == 1) {
                    drawCircle(color, 1.5.dp.toPx(), Offset(x(run[0].time), y(run[0].value)))
                    continue
                }
                val path = Path()
                run.forEachIndexed { i, point ->
                    if (i == 0) path.moveTo(x(point.time), y(point.value)) else path.lineTo(x(point.time), y(point.value))
                }
                val area = Path().apply {
                    addPath(path)
                    lineTo(x(run.last().time), lower)
                    lineTo(x(run.first().time), lower)
                    close()
                }
                drawPath(area, Brush.verticalGradient(listOf(color.copy(.22f), color.copy(.02f)), upper, lower))
                drawPath(path, color, style = Stroke(1.75.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round))
            }
            runs.lastOrNull()?.last()?.let { drawCircle(color, 3.5.dp.toPx(), Offset(x(it.time), y(it.value))) }
        }
    }
}

@Composable
private fun CardTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)

private class Detail(val label: String, val value: String?, val icon: ImageVector? = null)

private fun load(health: HealthReading) = health.load.takeIf { it.isNotEmpty() }?.joinToString(" · ")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailRows(rows: List<Detail>) {
    val shown = rows.filter { !it.value.isNullOrBlank() }
    shown.forEachIndexed { index, row ->
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(vertical = 8.dp).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
            if (row.icon != null) ShellIcon(ShellIcons.compact(row.icon), null, Modifier.size(18.dp), ShellColors.TextLo)
            // A long value moves below its label instead of breaking inside a word.
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(row.label, Modifier.padding(end = ItemGap), style = MaterialTheme.typography.bodyMedium, color = ShellColors.TextLo)
                Text(row.value.orEmpty(), style = MaterialTheme.typography.labelLarge)
            }
        }
        if (index < shown.lastIndex) GroupDivider(0.dp)
    }
}

@Composable
internal fun SystemDetails(health: HealthReading, viewAll: () -> Unit) {
    SurfaceCard {
        Column(Modifier.padding(start = CardInset, end = CardInset, top = 6.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardTitle("System details", Modifier.weight(1f))
                ShellyTextButton(viewAll, Modifier.offset(x = 10.dp)) { Text("View all") }
            }
            DetailRows(listOf(
                Detail("Hostname", health.hostname, ShellIcons.Dns),
                Detail("Operating system", health.system, ShellIcons.DesktopWindows),
                Detail("Architecture", health.architecture, ShellIcons.Memory),
                Detail("Uptime", health.uptime?.let(::uptimeText), ShellIcons.Restart),
                Detail("Load average", load(health), ShellIcons.Activity),
                Detail("Processes", health.processes?.toString(), ShellIcons.Grid),
                Detail("Services", health.running?.let { "$it / ${it + (health.failed ?: 0)} up" }, ShellIcons.Tune),
            ))
        }
    }
}

private const val CoreLimit = 8

@Composable
internal fun CoresCard(health: HealthReading, cores: List<Float>) {
    var all by rememberSaveable { mutableStateOf(false) }
    SurfaceCard {
        Column(Modifier.padding(start = CardInset, end = CardInset, top = CardInset, bottom = 4.dp)) {
            CardTitle("CPU cores")
            DetailRows(listOf(
                Detail("Logical cores", health.logicalCores?.toString()),
                Detail("Physical cores", health.physicalCores?.toString()),
                Detail("Load (1 / 5 / 15 min)", load(health)),
            ))
            val shown = if (all) cores else cores.take(CoreLimit)
            shown.forEachIndexed { index, value ->
                GroupDivider(0.dp)
                Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                    Text("Core ${index + 1}", Modifier.widthIn(min = 56.dp * scale), style = MaterialTheme.typography.bodyMedium)
                    Meter(value, ShellColors.ChartCpu, 7.dp, Modifier.weight(1f))
                    Text(value.short() + "%", Modifier.widthIn(min = 48.dp * scale), textAlign = TextAlign.End,
                        style = MaterialTheme.typography.labelLarge)
                }
            }
            if (cores.size > CoreLimit) {
                GroupDivider(0.dp)
                ShellyTextButton({ all = !all }, Modifier.offset(x = (-10).dp)) {
                    Text(if (all) "Show fewer" else "Show all ${cores.size} cores")
                }
            }
        }
    }
}

@Composable
private fun Meter(percent: Float, color: Color, height: Dp, modifier: Modifier = Modifier) {
    Box(modifier.height(height).clip(CircleShape).background(ShellColors.Raised)) {
        if (percent > 0f) Box(Modifier.fillMaxHeight().widthIn(min = height).fillMaxWidth((percent / 100f).coerceIn(0f, 1f))
            .background(color, CircleShape))
    }
}
