package com.shelly.app.ui.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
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
            Icon(ShellIcons.ExpandMore, "Change host", tint = ShellColors.TextLo)
        }
    }
    if (open) {
        var search by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Select a host") },
            text = {
                Column {
                    OutlinedTextField(
                        search,
                        { search = it },
                        Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("Search hosts") },
                    )
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        val matches =
                            hosts.filter {
                                it.label.contains(search, true) ||
                                    it.endpoint.contains(search, true)
                            }
                        if (matches.isEmpty())
                            item { Text("No matching hosts", Modifier.padding(16.dp)) }
                        items(matches.size) { index ->
                            val h = matches[index]
                            ListItem(
                                headlineContent = { Text(h.label) },
                                supportingContent = { Text(h.endpoint) },
                                trailingContent = {
                                    if (h.id == active?.id)
                                        Icon(ShellIcons.Check, null, tint = ShellColors.Accent)
                                },
                                modifier =
                                    Modifier.clickable {
                                        open = false
                                        select(h)
                                    },
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton({ open = false }) { Text("Cancel") } },
        )
    }
}

internal data class Usage(val name: String, val percent: Int, val detail: String)

internal fun resources(text: String): List<Usage> {
    val rows = text.lineSequence().map { it.trim().split(Regex("\\s+")) }.toList()
    val memory = rows.firstOrNull { it.firstOrNull() == "Mem:" }
    val root = rows.firstOrNull { it.lastOrNull() == "/" && it.size >= 6 }
    return buildList {
        val used = memory?.getOrNull(2)?.toLongOrNull()
        val total = memory?.getOrNull(1)?.toLongOrNull()
        if (used != null && total != null && total > 0 && used in 0..total) {
            add(Usage("Memory", (100.0 * used / total).toInt(), "$used / $total MiB"))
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
    if (metrics.isNotEmpty())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            metrics.forEachIndexed { i, m ->
                val tint =
                    if (m.percent >= 90) ShellColors.Amber
                    else if (i == 0) ShellColors.Sky else ShellColors.Online
                SurfaceCard(Modifier.weight(1f)) {
                    Column(
                        Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(if (m.name == "Memory") ShellIcons.Ram else ShellIcons.Storage, null, Modifier.size(20.dp), tint)
                            Text(m.name, style = MaterialTheme.typography.labelLarge, color = ShellColors.TextLo)
                        }
                        Text("${m.percent}%", style = MaterialTheme.typography.headlineMedium)
                        LinearProgressIndicator(
                            progress = { m.percent / 100f },
                            color = tint,
                            trackColor = ShellColors.Raised,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            m.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = ShellColors.TextLo,
                        )
                    }
                }
            }
        }
    if (samples.isNotEmpty())
        Panel("CPU · ${samples.last().toInt()}%", "Last ${samples.size} readings", ShellIcons.Memory) {
            val grid = ShellColors.Outline
            val color = ShellColors.Accent
            Canvas(Modifier.fillMaxWidth().height(104.dp).padding(vertical = 4.dp)) {
                for (i in 0..4) {
                    val y = size.height * i / 4
                    drawLine(grid.copy(alpha = .6f), Offset(0f, y), Offset(size.width, y))
                }
                val readings = samples.takeLast(60)
                val dx = (size.width - 8.dp.toPx()) / 59
                val end = size.width - 4.dp.toPx()
                val start = end - dx * (readings.size - 1)
                val line = Path()
                var lastY = 0f
                readings.forEachIndexed { i, n ->
                    val x = start + i * dx
                    lastY = size.height * (1 - n.coerceIn(0f, 100f) / 100)
                    if (i == 0) line.moveTo(x, lastY) else line.lineTo(x, lastY)
                }
                val area = Path().apply {
                    addPath(line)
                    lineTo(end, size.height)
                    lineTo(start, size.height)
                    close()
                }
                drawPath(area, Brush.verticalGradient(listOf(color.copy(.35f), color.copy(.02f))))
                drawPath(line, color, style = Stroke(2.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawCircle(color, 4.dp.toPx(), Offset(end, lastY))
            }
        }
}
