package com.shelly.app.ui.navigation

import com.shelly.app.ui.components.PixelLoader
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Feature
import com.shelly.app.data.WorkspaceSettings
import com.shelly.app.data.Host
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

internal data class MonitorReading(
    val output: String,
    val samples: List<Float> = emptyList(),
    val stamp: String = "",
    val warning: String = "",
    val paused: Boolean = false,
    val refreshing: Boolean = false,
    val interval: Int = 5,
    val order: String = "CPU",
)

private val sections =
    listOf(
        "Health" to ShellIcons.MonitorHeart,
        "Processes" to ShellIcons.Activity,
        "Services" to ShellIcons.Layers,
        "Journal" to ShellIcons.Logs,
        "Docker" to ShellIcons.Container,
        "Podman" to ShellIcons.Box,
    )

@Composable
internal fun MonitorView(
    hosts: List<Host>,
    host: Host?,
    mode: String,
    target: String,
    reading: MonitorReading,
    selectHost: (Host) -> Unit,
    changeMode: (String, String) -> Unit,
    togglePause: () -> Unit,
    changeInterval: (Int) -> Unit,
    refresh: () -> Unit,
    changeOrder: (String) -> Unit,
    review: ((String) -> Unit)?,
    waiting: Boolean,
    result: String,
    failed: Boolean,
    request: (String) -> Unit,
) {
    val source =
        if (mode == "Journal" && target.isNotEmpty()) "Services" else mode.removeSuffix(" logs")
    val isList = mode in listOf("Processes", "Services", "Docker", "Podman")
    var filter by remember(host?.id, mode, target) { mutableStateOf("") }
    val lines =
        remember(reading.output, filter) {
            reading.output.lineSequence().filter { it.contains(filter, ignoreCase = true) }.toList()
        }
    val shown = remember(lines) { lines.joinToString("\n") }
    val rows =
        remember(mode, lines, reading.warning) {
            if (isList && reading.warning.isEmpty())
                lines.mapNotNull { parseMonitorRow(mode, it) }.take(100)
            else emptyList()
        }
    val list = rememberLazyListState()
    LaunchedEffect(host?.id, mode, target) { list.scrollToItem(0) }
    BackHandler(target.isNotBlank()) { changeMode(source, "") }
    val inset = LocalDockInset.current
    ConstrainedContent(Modifier.statusBarsPadding().imePadding()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(start = PageGutter, end = PageGutter, bottom = inset + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { WorkspaceTitle("Monitor", mark = true, horizontalPadding = 0.dp) }
            item { HostSelector(hosts, host, selectHost) }
            item { SectionPicker(source) { changeMode(it, "") } }
            if (target.isNotBlank())
                item {
                    Surface(
                        { changeMode(source, "") },
                        shape = ControlShape,
                        color = ShellColors.AccentSurface,
                    ) {
                        Row(
                            Modifier.fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ShellIcon(ShellIcons.Logs, null, Modifier.size(20.dp), ShellColors.Accent)
                            Text(
                                target,
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            ShellIcon(ShellIcons.Close, "Back to $source", tint = ShellColors.Accent)
                        }
                    }
                }
            item { RefreshControls(reading, togglePause, changeInterval, refresh) }
            if (reading.warning.isNotEmpty())
                item {
                    SurfaceCard {
                        StatusBanner(reading.warning, true)
                        TextButton(refresh, Modifier.padding(horizontal = 8.dp)) { Text("Retry") }
                    }
                }
            if (waiting) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (result.isNotEmpty()) item { StatusBanner(result, failed, successPose = Pose.Health) }
            if (mode != "Health")
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SearchField(
                            filter,
                            { filter = it },
                            if (
                                mode == "Processes" &&
                                    (androidx.compose.ui.platform.LocalConfiguration.current
                                        .screenWidthDp < 380 ||
                                        LocalDensity.current.fontScale > 1.15f)
                            )
                                "Filter"
                            else "Filter $mode",
                            Modifier.weight(1f),
                            compact = true,
                        )
                        if (mode == "Processes")
                            ChoiceMenu(
                                reading.order,
                                listOf("CPU", "Memory"),
                                ShellIcons.Sort,
                                "Sort processes",
                                changeOrder,
                            )
                    }
                }
            if (mode == "Health" && reading.output.isNotBlank()) {
                item { Overview(reading.output, reading.samples) }
            }
            if (reading.output.isBlank() && reading.stamp.isEmpty() && reading.warning.isEmpty())
                item {
                    if (reading.paused && !reading.refreshing)
                        WorkspaceEmpty(
                            Pose.Paused,
                            "Monitoring paused",
                            "Tap refresh for one reading or resume live updates.",
                        )
                    else
                        SurfaceCard {
                            Row(
                                Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                PixelLoader(Modifier.size(20.dp))
                                Text(
                                    "Fetching ${mode.lowercase()}…",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                }
            if (
                reading.output.isNotBlank() &&
                    (review != null || (isList && reading.warning.isEmpty()))
            )
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (isList && reading.warning.isEmpty())
                            Text(
                                "${rows.size} shown",
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.titleSmall,
                                color = ShellColors.TextLo,
                            )
                        if (review != null && shown.isNotBlank())
                            FilledTonalButton(
                                { review(shown) },
                                if (isList) Modifier else Modifier.fillMaxWidth(),
                            ) {
                                ShellIcon(ShellIcons.AutoAwesome, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Review with AI")
                            }
                    }
                }
            if (isList && reading.warning.isEmpty()) {
                itemsIndexed(rows, key = { index, row -> "$mode-$index-${row.id}" }) { _, row ->
                    MonitorCard(row, waiting, request) {
                        changeMode(if (mode == "Services") "Journal" else "$mode logs", row.id)
                    }
                }
            }
            if (
                reading.stamp.isNotEmpty() &&
                    reading.warning.isEmpty() &&
                    (if (isList) rows.isEmpty() else shown.isBlank())
            )
                item {
                    WorkspaceEmpty(
                        ShellIcons.SearchOff,
                        if (filter.isBlank()) "No entries" else "No matching entries",
                        if (filter.isBlank()) "The host returned no entries for this view."
                        else "Try a different filter.",
                    )
                }
            if ((!isList || reading.warning.isNotEmpty()) && shown.isNotBlank())
                item { Readings(mode, target, shown) }
        }
    }
}

@Composable
private fun SectionPicker(active: String, choose: (String) -> Unit) {
    val containers = LocalWorkspace.current.shows(Feature.Containers)
    val visible = if (containers) sections else sections.filterNot { it.first == "Docker" || it.first == "Podman" }
    SurfaceCard {
        BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup().padding(6.dp)) {
            val scale = LocalDensity.current.fontScale
            val columns =
                when {
                    maxWidth >= 102.dp * visible.size * scale -> visible.size
                    !containers -> 2
                    maxWidth >= 264.dp * scale -> 3
                    else -> 2
                }
            val inline = maxWidth / columns >= 102.dp * scale
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (group in visible.chunked(columns)) Row(
                    Modifier.height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for ((name, icon) in group) {
                        val selected = name == active
                        val tint = if (selected) ShellColors.Accent else ShellColors.TextLo
                        val fill by
                            animateColorAsState(
                                if (selected) ShellColors.AccentSurface else Color.Transparent,
                                label = "Monitor tab",
                            )
                        Box(
                            Modifier.weight(1f)
                                .fillMaxHeight()
                                .heightIn(min = 48.dp)
                                .clip(ControlShape)
                                .background(fill)
                                .selectable(selected, role = Role.Tab) { choose(name) }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (inline)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    ShellIcon(icon, null, Modifier.size(17.dp), tint)
                                    Text(
                                        name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = tint,
                                    )
                                }
                            else
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    ShellIcon(icon, null, Modifier.size(18.dp), tint)
                                    Text(
                                        name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = tint,
                                    )
                                }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RefreshControls(
    reading: MonitorReading,
    pause: () -> Unit,
    interval: (Int) -> Unit,
    refresh: () -> Unit,
) {
    val (state, tone) =
        when {
            reading.warning.isNotEmpty() -> "Stopped" to ShellColors.Danger
            reading.refreshing -> "Updating" to ShellColors.Sky
            reading.paused -> "Paused" to ShellColors.Amber
            reading.stamp.isEmpty() -> "Connecting" to ShellColors.TextLo
            else -> "Live" to ShellColors.Online
        }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier.size(16.dp).background(tone.copy(.15f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(8.dp).background(tone, CircleShape))
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(state, color = tone, style = MaterialTheme.typography.titleSmall)
            if (reading.stamp.isNotEmpty())
                Text(
                    reading.stamp,
                    color = ShellColors.TextLo,
                    style = MaterialTheme.typography.bodySmall,
                )
        }
        ChoiceMenu(
            "${reading.interval}s",
            WorkspaceSettings.intervals.map { "${it}s" },
            ShellIcons.Schedule,
            "Refresh interval",
        ) {
            interval(it.removeSuffix("s").toInt())
        }
        FilledTonalIconButton(pause) {
            ShellIcon(
                if (reading.paused) ShellIcons.PlayArrow else ShellIcons.Pause,
                if (reading.paused) "Resume" else "Pause",
                Modifier.size(18.dp),
            )
        }
        FilledIconButton(refresh, enabled = !reading.refreshing) {
            ShellIcon(ShellIcons.Refresh, "Refresh", Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun ChoiceMenu(
    choice: String,
    options: List<String>,
    icon: ImageVector,
    label: String,
    select: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            { expanded = true },
            shape = CircleShape,
            color = ShellColors.Surface,
            border = BorderStroke(1.dp, CardBorder),
        ) {
            Row(
                Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ShellIcon(icon, label, Modifier.size(18.dp), ShellColors.Accent)
                Text(choice, style = MaterialTheme.typography.labelLarge)
                ShellIcon(ShellIcons.ExpandMore, null, Modifier.size(16.dp))
            }
        }
        ShellMenu(expanded, { expanded = false }) {
            Text(
                label,
                Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = ShellColors.TextLo,
            )
            for (option in options) ShellMenuItem(
                { Text(option) },
                {
                    expanded = false
                    select(option)
                },
                trailingIcon = { if (option == choice) ShellIcon(ShellIcons.Check, "Selected") },
            )
        }
    }
}

@Composable
private fun Readings(mode: String, target: String, shown: String) {
    var expanded by remember(mode, target) { mutableStateOf(mode != "Health") }
    SurfaceCard {
        Row(
            Modifier.fillMaxWidth()
                .clickable { expanded = !expanded }
                .heightIn(min = 60.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ShellIcon(ShellIcons.Logs, null, Modifier.size(20.dp), ShellColors.Accent)
            Text(
                if (mode == "Health") "System details" else mode,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            ShellIcon(
                if (expanded) ShellIcons.ExpandLess else ShellIcons.ExpandMore,
                if (expanded) "Hide details" else "Show readings",
            )
        }
        if (expanded) {
            val palette = ShellColors
            val text =
                remember(shown, mode, palette) {
                    buildAnnotatedString {
                        val lines = shown.take(32000).lines()
                        lines.forEachIndexed { index, line ->
                            val header = mode == "Health" && line.startsWith("· ")
                            val tint =
                                when {
                                    header -> palette.Accent
                                    line.contains("error", true) || line.contains("failed", true) ->
                                        palette.Danger
                                    line.contains("warn", true) -> palette.Amber
                                    else -> palette.TextHi
                                }
                            if (index > 0) append(if (header) "\n\n" else "\n")
                            withStyle(
                                SpanStyle(
                                    color = tint,
                                    fontWeight =
                                        if (header) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            ) {
                                append(line)
                            }
                        }
                        if (shown.length > 32000) append("\n… Output shortened")
                    }
                }
            SelectionContainer {
                Text(
                    text,
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp)
                        .background(palette.Ink, ControlShape)
                        .padding(12.dp),
                    fontFamily = Mono,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
