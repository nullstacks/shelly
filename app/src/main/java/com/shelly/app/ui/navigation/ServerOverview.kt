package com.shelly.app.ui.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Host
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

@Composable
internal fun HostSelector(hosts: List<Host>, active: Host?, select: (Host) -> Unit) {
    var open by remember { mutableStateOf(false) }
    if (hosts.isEmpty()) return
    Surface(
        { open = true },
        Modifier.fillMaxWidth(),
        shape = CardShape,
        color = ShellColors.Surface,
        border = BorderStroke(1.dp, CardBorder),
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconTile(ShellIcons.Dns, ShellColors.Sky)
            Column(Modifier.weight(1f)) {
                Text(
                    active?.label ?: "Select a host",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    active?.endpoint ?: "Choose a saved connection",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                    color = ShellColors.TextLo,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ShellIcon(ShellIcons.ExpandMore, "Change host", tint = ShellColors.TextLo)
        }
    }
    if (open)
        HostPicker(hosts, active?.id, { open = false }) {
            open = false
            select(it)
        }
}

/** Compiled once; monitor output is split on every refresh. */
internal val Whitespace = Regex("\\s+")

internal data class Usage(val name: String, val percent: Int, val detail: String)

internal fun resources(text: String): List<Usage> {
    val rows = text.lineSequence().map { it.trim().split(Whitespace) }.toList()
    val memory = rows.firstOrNull { it.firstOrNull() == "Mem:" }
    val root = rows.firstOrNull { it.lastOrNull() == "/" && it.size >= 6 }
    return buildList {
        val used = memory?.getOrNull(2)?.toLongOrNull()
        val total = memory?.getOrNull(1)?.toLongOrNull()
        if (used != null && total != null && total > 0 && used in 0..total) {
            val detail =
                if (total >= 10240)
                    java.lang.String.format(
                        java.util.Locale.ROOT,
                        "%.1f / %.1f GiB",
                        used / 1024.0,
                        total / 1024.0,
                    )
                else "$used / $total MiB"
            add(Usage("Memory", (100.0 * used / total).toInt(), detail))
        }
        val percent = root?.get(4)?.removeSuffix("%")?.toIntOrNull()
        if (root != null && percent != null && percent in 0..100) {
            add(Usage("Root disk", percent, "${root[2]} / ${root[1]}"))
        }
    }
}

@Composable
internal fun Overview(output: String, samples: List<Float>) {
    val metrics = remember(output) { resources(output) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (metrics.isNotEmpty())
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 308.dp * LocalDensity.current.fontScale) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        metrics.forEach { ResourceGauge(it) }
                    }
                } else
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        metrics.forEach { ResourceGauge(it, Modifier.weight(1f)) }
                    }
            }
        SurfaceCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ShellIcon(ShellIcons.Memory, null, Modifier.size(20.dp), ShellColors.Accent)
                    Text("CPU", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (samples.isNotEmpty())
                        Text(
                            "${samples.last().toInt()}%",
                            style = MaterialTheme.typography.headlineSmall,
                            color = ShellColors.Accent,
                        )
                }
                if (samples.isEmpty()) {
                    Text(
                        "CPU usage needs two readings.",
                        color = ShellColors.TextLo,
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    CpuChart(samples)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        val readings = samples.takeLast(60)
                        Text(
                            "Avg ${readings.average().toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = ShellColors.TextLo,
                        )
                        Text(
                            "Peak ${readings.max().toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = ShellColors.TextLo,
                        )
                        Text(
                            if (readings.size == 1) "1 sample" else "${readings.size} samples",
                            style = MaterialTheme.typography.labelMedium,
                            color = ShellColors.TextLo,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResourceGauge(metric: Usage, modifier: Modifier = Modifier) {
    val memory = metric.name == "Memory"
    val tint =
        when {
            metric.percent >= 90 -> ShellColors.Amber
            memory -> ShellColors.Sky
            else -> ShellColors.Online
        }
    val track = ShellColors.Raised
    val progress by animateFloatAsState(metric.percent / 100f, label = metric.name)
    SurfaceCard(modifier) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(tint.copy(.08f), ShellColors.Surface)))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().padding(3.dp)) {
                        val stroke = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
                        drawArc(track, 130f, 280f, false, style = stroke)
                        drawArc(tint, 130f, 280f * progress, false, style = stroke)
                    }
                    ShellIcon(
                        if (memory) ShellIcons.Ram else ShellIcons.Storage,
                        null,
                        Modifier.size(18.dp),
                        tint,
                    )
                }
                Column {
                    Text(
                        metric.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = ShellColors.TextLo,
                    )
                    Text("${metric.percent}%", style = MaterialTheme.typography.headlineSmall)
                }
            }
            Text(
                metric.detail,
                style = MaterialTheme.typography.bodySmall,
                color = ShellColors.TextLo,
            )
        }
    }
}

@Composable
private fun CpuChart(samples: List<Float>) {
    val grid = ShellColors.Outline
    val color = ShellColors.Accent
    Canvas(Modifier.fillMaxWidth().height(76.dp).padding(vertical = 4.dp)) {
        for (i in 0..4) {
            val y = size.height * i / 4
            drawLine(grid.copy(alpha = .6f), Offset(0f, y), Offset(size.width, y))
        }
        val readings = samples.takeLast(60)
        val dx = (size.width - 8.dp.toPx()) / (readings.size - 1).coerceAtLeast(1)
        val end = size.width - 4.dp.toPx()
        val start = end - dx * (readings.size - 1)
        val line = Path()
        var lastY = 0f
        readings.forEachIndexed { i, n ->
            val x = start + i * dx
            lastY = size.height * (1 - n.coerceIn(0f, 100f) / 100)
            if (i == 0) line.moveTo(x, lastY) else line.lineTo(x, lastY)
        }
        val area =
            Path().apply {
                addPath(line)
                lineTo(end, size.height)
                lineTo(start, size.height)
                close()
            }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(.35f), color.copy(.02f))))
        drawPath(
            line,
            color,
            style = Stroke(2.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round),
        )
        drawCircle(color.copy(alpha = .2f), 8.dp.toPx(), Offset(end, lastY))
        drawCircle(color, 4.dp.toPx(), Offset(end, lastY))
    }
}
