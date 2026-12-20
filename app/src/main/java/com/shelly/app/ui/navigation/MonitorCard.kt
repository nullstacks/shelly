package com.shelly.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

@Composable
internal fun MonitorCard(
    row: MonitorRow,
    waiting: Boolean,
    request: (String) -> Unit,
    logs: () -> Unit,
) {
    val process = row.mode == "Processes"
    val (icon, color) =
        when (row.mode) {
            "Processes" -> ShellIcons.Terminal to ShellColors.Sky
            "Services" -> ShellIcons.Layers to ShellColors.Lilac
            "Docker" -> ShellIcons.Container to ShellColors.Sky
            else -> ShellIcons.Box to ShellColors.Amber
        }
    SurfaceCard {
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconTile(icon, color, 36.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        row.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (row.description.isNotBlank())
                        Text(
                            row.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = ShellColors.TextLo,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                }
                if (!LocalWorkspace.current.readOnlyMonitor) Box {
                    var open by remember(row.id, row.name) { mutableStateOf(false) }
                    IconButton({ open = true }, enabled = !waiting) {
                        ShellIcon(
                            ShellIcons.MoreVert,
                            "Actions for ${row.name}",
                            tint = ShellColors.TextLo,
                        )
                    }
                    ShellMenu(open, { open = false }) {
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
                            ShellMenuItem(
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
            if (process) {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(end = 8.dp)) {
                    val stack =
                        maxWidth <
                            286.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Meter("CPU", row.cpu, ShellColors.Sky)
                            Meter("RAM", row.memory, ShellColors.Online)
                            if (!stack) Elapsed(row.state, false)
                        }
                        if (stack) Elapsed(row.state, true)
                    }
                }
            } else
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val tint =
                        when (row.state.substringBefore(" ").lowercase()) {
                            "up",
                            "running",
                            "listening" -> ShellColors.Online
                            "failed",
                            "dead",
                            "exited" -> ShellColors.Danger
                            else -> ShellColors.Amber
                        }
                    Box(Modifier.weight(1f)) {
                        Text(
                            row.state.replaceFirstChar { it.uppercaseChar() },
                            Modifier.background(tint.copy(alpha = .10f), ControlShape)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            color = tint,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    TextButton(logs) {
                        ShellIcon(ShellIcons.Logs, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Logs")
                    }
                }
        }
    }
}

@Composable
private fun RowScope.Meter(label: String, value: String, tint: Color) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("$label $value%", color = tint, style = MaterialTheme.typography.labelMedium)
        Box(Modifier.fillMaxWidth().height(4.dp).background(ShellColors.Raised, CircleShape)) {
            val percent = value.replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f
            Box(
                Modifier.fillMaxHeight()
                    .fillMaxWidth((percent / 100).coerceIn(0f, 1f))
                    .background(tint, CircleShape)
            )
        }
    }
}

@Composable
private fun Elapsed(time: String, label: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ShellIcon(
            ShellIcons.Schedule,
            if (label) null else "Elapsed time",
            Modifier.size(14.dp),
            ShellColors.TextLo,
        )
        if (label)
            Text("Elapsed", style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
        Text(
            time,
            color = ShellColors.TextLo,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = Mono,
        )
    }
}
