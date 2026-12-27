package com.shelly.app.ui.navigation

import com.shelly.app.ui.design.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.quote
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

internal data class MonitorRow(
    val mode: String,
    val id: String,
    val name: String,
    val description: String,
    val state: String,
    val cpu: String = "",
    val memory: String = "",
) {
    val verbs
        get() =
            when (mode) {
                "Processes" -> listOf("Terminate")
                "Services" -> listOf("start", "stop", "restart")
                else -> listOf("start", "stop", "restart", "pause", "unpause")
            }

    fun command(verb: String): String {
        require(verb in verbs)
        return when (mode) {
            "Processes" -> "test \"\$(ps -p $id -o comm=)\" = " + quote(name) + " && kill -TERM $id"
            "Services" -> "systemctl --no-ask-password $verb " + quote(id)
            "Docker",
            "Podman" -> mode.lowercase() + " $verb " + quote(id)
            else -> error("Unsupported monitor action")
        }
    }
}

private val columns = Regex("\\s+")
private val identifier = Regex("[a-zA-Z0-9_@][a-zA-Z0-9_.@-]*")

internal fun parseMonitorRow(mode: String, line: String): MonitorRow? {
    val input = line.trim().removePrefix("●").trimStart()
    val fields =
        input.split(
            columns,
            limit =
                when (mode) {
                    "Processes" -> 6
                    "Services" -> 5
                    else -> 3
                },
        )
    val id = fields.first()
    if (!identifier.matches(id)) return null
    return when (mode) {
        "Processes" -> {
            if (fields.size < 6 || (id.toIntOrNull() ?: 0) <= 1) return null
            MonitorRow(
                mode,
                id,
                fields[5],
                "PID $id · ${fields[1]}",
                fields[4],
                fields[2],
                fields[3],
            )
        }
        "Services" -> {
            if (fields.size < 4 || !id.endsWith(".service")) return null
            MonitorRow(
                mode,
                id,
                id.removeSuffix(".service"),
                fields.getOrNull(4).orEmpty(),
                fields[3],
            )
        }
        "Docker",
        "Podman" -> {
            if (fields.size < 3) return null
            MonitorRow(mode, id, fields[1], id, fields[2])
        }
        else -> null
    }
}

/** One row of the grouped list. [first] and [last] round the outer corners of the shared card. */
@Composable
internal fun MonitorCard(
    row: MonitorRow,
    waiting: Boolean,
    request: (String) -> Unit,
    stack: Boolean = false,
    first: Boolean = true,
    last: Boolean = true,
    order: String = "CPU",
    logs: () -> Unit,
) {
    val process = row.mode == "Processes"
    val readOnly = LocalWorkspace.current.readOnlyMonitor
    Column(Modifier.fillMaxWidth().groupedCard(first, last)) {
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(start = CardInset, top = 8.dp, end = if (process && readOnly) CardInset else 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint = stateTint(row.state)
            if (!process) {
                Box(Modifier.size(8.dp).background(tint, CircleShape))
                Spacer(Modifier.width(ItemGap))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    row.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val detail = if (process) "${row.description} · ${row.state}" else row.description
                if (detail.isNotBlank())
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = ShellColors.TextLo,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                if (!process)
                    Text(
                        row.state.replaceFirstChar { it.uppercaseChar() },
                        color = tint,
                        style = MaterialTheme.typography.bodySmall,
                    )
                if (process && stack)
                    Row(horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                        Metric("CPU", row.cpu, order == "CPU", true)
                        Metric("RAM", row.memory, order == "Memory", true)
                    }
            }
            if (process && !stack) {
                Spacer(Modifier.width(8.dp))
                Metric("CPU", row.cpu, order == "CPU", false)
                Metric("RAM", row.memory, order == "Memory", false)
            }
            if (!process) ShellyTextButton(logs) { Text("Logs") }
            if (!readOnly) Box {
                var open by remember(row.id, row.name) { mutableStateOf(false) }
                ShellyIconButton({ open = true }, enabled = !waiting) {
                    ShellIcon(
                        ShellIcons.MoreVert,
                        "Actions for ${row.name}",
                        tint = ShellColors.TextLo,
                    )
                }
                ShellyMenu(open, { open = false }) {
                    for (verb in row.verbs) {
                        val symbol =
                            when (verb) {
                                "restart" -> ShellIcons.Restart
                                "pause" -> ShellIcons.Pause
                                "Terminate",
                                "stop" -> ShellIcons.Stop
                                "start" -> ShellIcons.Power
                                else -> ShellIcons.PlayArrow
                            }
                        val tint =
                            if (verb == "Terminate" || verb == "stop") ShellColors.Danger
                            else ShellColors.TextHi
                        ShellyMenuItem(
                            {
                                Text(verb.replaceFirstChar { it.uppercaseChar() }, color = tint)
                            },
                            {
                                open = false
                                request(row.command(verb))
                            },
                            leadingIcon = { ShellIcon(symbol, null, tint = tint) },
                            enabled = !waiting,
                        )
                    }
                }
            }
        }
        if (!last) GroupDivider(if (process) CardInset else CardInset + 8.dp + ItemGap)
    }
}

@Composable
private fun stateTint(state: String): Color =
    when (state.substringBefore(" ").lowercase()) {
        "up",
        "running",
        "listening" -> ShellColors.Online
        "failed",
        "dead",
        "exited" -> ShellColors.Danger
        else -> ShellColors.Amber
    }

/** Matches [SurfaceCard], with the outline left open where the next row continues. */
@Composable
private fun Modifier.groupedCard(first: Boolean, last: Boolean): Modifier {
    val radius = 18.dp
    val top = if (first) radius else 0.dp
    val bottom = if (last) radius else 0.dp
    val outline = CardBorder
    return clip(RoundedCornerShape(top, top, bottom, bottom))
        .background(ShellColors.Surface)
        .drawWithContent {
            drawContent()
            val r = radius.toPx()
            val above = if (first) 0f else r * 2
            val below = if (last) 0f else r * 2
            // Half of the stroke falls outside the clip, which leaves a one pixel hairline.
            drawRoundRect(
                outline,
                Offset(0f, -above),
                Size(size.width, size.height + above + below),
                CornerRadius(r),
                Stroke(2f),
            )
        }
}

@Composable
private fun Metric(label: String, value: String, strong: Boolean, inline: Boolean) {
    val amount: @Composable () -> Unit = {
        Text(
            "$value%",
            color = if (strong) ShellColors.TextHi else ShellColors.TextLo,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
    val name: @Composable () -> Unit = {
        Text(label, color = ShellColors.TextLo, style = MaterialTheme.typography.labelSmall)
    }
    if (inline)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            name()
            amount()
        }
    else
        Column(Modifier.widthIn(min = 52.dp), horizontalAlignment = Alignment.End) {
            amount()
            name()
        }
}
