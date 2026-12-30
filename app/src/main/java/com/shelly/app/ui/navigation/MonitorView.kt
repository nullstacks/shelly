package com.shelly.app.ui.navigation

import com.shelly.app.ui.design.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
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
    val stamp: String = "",
    val warning: String = "",
    val paused: Boolean = false,
    val refreshing: Boolean = false,
    val interval: Int = 5,
    val order: String = "CPU",
    val health: HealthReading? = null,
    val cores: List<Float> = emptyList(),
    val history: List<HealthSample> = emptyList(),
)

private val sections = listOf("Health", "Processes", "Services", "Journal", "Docker", "Podman")

/** Rows of a list touch each other, so the other blocks carry their own gap. */
private fun LazyListScope.block(content: @Composable () -> Unit) = item {
    Box(Modifier.fillMaxWidth().padding(bottom = ItemGap)) { content() }
}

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
    val shown = remember(reading.output, filter) {
        if (filter.isEmpty()) reading.output
        else reading.output.lineSequence().filter { it.contains(filter, ignoreCase = true) }.joinToString("\n")
    }
    val rows = remember(mode, shown, reading.warning) {
        if (isList && reading.warning.isEmpty())
            shown.lineSequence().mapNotNull { parseMonitorRow(mode, it) }.take(100).toList()
        else emptyList()
    }
    val rowKeys = remember(mode, rows) {
        val counts = mutableMapOf<String, Int>()
        rows.map { row ->
            val occurrence = counts.getOrDefault(row.id, 0)
            counts[row.id] = occurrence + 1
            "$mode:$occurrence:${row.id}"
        }
    }
    var showRaw by remember(host?.id, mode) { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(host?.id, mode, target) { list.scrollToItem(0) }
    BackHandler(target.isNotBlank()) { changeMode(source, "") }
    val inset = LocalDockInset.current
    ConstrainedContent(Modifier.statusBarsPadding().imePadding()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val stack = maxWidth - PageGutter * 2 - 32.dp < 286.dp * LocalDensity.current.fontScale
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                contentPadding =
                    PaddingValues(start = PageGutter, end = PageGutter, bottom = inset + 24.dp),
            ) {
                block { WorkspaceTitle("Monitor", mark = true, horizontalPadding = 0.dp) }
                block {
                    SurfaceCard {
                        HostSelector(hosts, host, embedded = true, select = selectHost)
                        GroupDivider(CardInset)
                        RefreshControls(reading, togglePause, changeInterval, refresh)
                    }
                }
                block { SectionPicker(source) { changeMode(it, "") } }
                if (target.isNotBlank())
                    block {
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
                if (reading.warning.isNotEmpty())
                    block {
                        SurfaceCard {
                            StatusBanner(reading.warning, true)
                            ShellyTextButton(refresh, Modifier.padding(horizontal = 8.dp)) { Text("Retry") }
                        }
                    }
                if (waiting) block { ShellyProgress(Modifier.fillMaxWidth()) }
                if (result.isNotEmpty()) block { StatusBanner(result, failed, successPose = Pose.Health) }
                if (mode != "Health")
                    block {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ShellySearchBar(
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
                                    select = changeOrder,
                                )
                        }
                    }
                val health = reading.health?.takeIf { mode == "Health" && reading.output.isNotBlank() && !it.isEmpty }
                if (health != null) {
                    block { HealthTiles(health, reading.history) }
                    block { HistoryCard(reading.history, reading.interval) }
                    block { SystemDetails(health) { showRaw = true } }
                    if (health.logicalCores != null) block { CoresCard(health, reading.cores) }
                }
                if (reading.output.isBlank() && reading.stamp.isEmpty() && reading.warning.isEmpty())
                    block {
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
                                    com.shelly.app.ui.design.ShellyProgress(Modifier.size(20.dp))
                                    Text(
                                        "Fetching ${mode.lowercase()}…",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                    }
                val reviewable = review != null && shown.isNotBlank()
                if (mode != "Health" && reading.output.isNotBlank() && (reviewable || (isList && reading.warning.isEmpty())))
                    block {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (isList && reading.warning.isEmpty()) "${rows.size} shown" else "",
                                Modifier.weight(1f).padding(start = CardInset),
                                style = MaterialTheme.typography.bodyMedium,
                                color = ShellColors.TextLo,
                            )
                            if (review != null && reviewable) ReviewButton { review(shown) }
                        }
                    }
                if (isList && reading.warning.isEmpty()) {
                    itemsIndexed(rows, key = { index, _ -> rowKeys[index] }, contentType = { _, _ -> mode }) { index, row ->
                        MonitorCard(row, waiting, request, stack, index == 0, index == rows.lastIndex, reading.order) {
                            changeMode(if (mode == "Services") "Journal" else "$mode logs", row.id)
                        }
                    }
                }
                if (
                    reading.stamp.isNotEmpty() &&
                        reading.warning.isEmpty() &&
                        (if (isList) rows.isEmpty() else shown.isBlank())
                )
                    block {
                        WorkspaceEmpty(
                            ShellIcons.SearchOff,
                            if (filter.isBlank()) "No entries" else "No matching entries",
                            if (filter.isBlank()) "The host returned no entries for this view."
                            else "Try a different filter.",
                        )
                    }
                if (health == null && (!isList || reading.warning.isNotEmpty()) && shown.isNotBlank())
                    block { Readings(mode, target, shown) }
                if (mode == "Health" && review != null && reviewable)
                    block {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { ReviewButton { review(shown) } }
                    }
            }
        }
    }
    if (showRaw && mode == "Health") RawReadingsSheet(reading.output) { showRaw = false }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun RawReadingsSheet(text: String, close: () -> Unit) {
    ShellySheet(close) {
        Text("All readings", Modifier.padding(horizontal = PageGutter).padding(bottom = ItemGap).semantics { heading() },
            style = MaterialTheme.typography.titleLarge)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = PageGutter).padding(bottom = 24.dp)) {
            RawReadings("Health", text)
        }
    }
}

@Composable
private fun ReviewButton(onClick: () -> Unit) {
    ShellyTextButton(onClick) {
        ShellIcon(ShellIcons.compact(ShellIcons.Assistant), null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Review with AI")
    }
}

/** One scrolling row that runs to the screen edges, so a cut-off chip shows there is more. */
@Composable
private fun SectionPicker(active: String, choose: (String) -> Unit) {
    val containers = LocalWorkspace.current.shows(Feature.Containers)
    val visible = if (containers) sections else sections.filterNot { it == "Docker" || it == "Podman" }
    val selection = rememberSelection(active)
    Row(
        Modifier.layout { measurable, constraints ->
            val gutter = PageGutter.roundToPx()
            val width = constraints.maxWidth + gutter * 2
            val row = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
            layout(constraints.maxWidth, row.height) { row.placeRelative(-gutter, 0) }
        }.horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = PageGutter)
            .slidingSelection(selection, ShellColors.Accent, rest = ShellColors.Raised),
        horizontalArrangement = Arrangement.spacedBy(ListGap),
    ) {
        for (name in visible) {
            val view = remember { BringIntoViewRequester() }
            val selected = name == active
            LaunchedEffect(selected) { if (selected) view.bringIntoView() }
            val ink by animateColorAsState(if (selected) MaterialTheme.colorScheme.onPrimary else ShellColors.TextHi, label = "Section")
            Box(
                Modifier.bringIntoViewRequester(view).heightIn(min = 48.dp)
                    .selectable(selected, role = Role.Tab) { choose(name) }
                    .padding(vertical = 6.dp).heightIn(min = 36.dp).selectionItem(selection, name).padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text(name, color = ink, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
        Modifier.fillMaxWidth().padding(start = CardInset, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(tone, CircleShape))
        // The time moves below the state on narrow screens and with large text.
        FlowRow(
            Modifier.weight(1f).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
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
            quiet = true,
        ) {
            interval(it.removeSuffix("s").toInt())
        }
        ShellyIconButton(pause) {
            ShellIcon(
                if (reading.paused) ShellIcons.PlayArrow else ShellIcons.Pause,
                if (reading.paused) "Resume" else "Pause",
                Modifier.size(20.dp),
            )
        }
        ShellyIconButton(refresh, enabled = !reading.refreshing) {
            ShellIcon(ShellIcons.compact(ShellIcons.Refresh), "Refresh", Modifier.size(20.dp))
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
        if (expanded) RawReadings(mode, shown, Modifier.padding(horizontal = CardInset).padding(bottom = CardInset))
    }
}

@Composable
private fun RawReadings(mode: String, shown: String, modifier: Modifier = Modifier) {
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
            modifier.fillMaxWidth()
                .background(palette.Ink, ControlShape)
                .padding(12.dp),
            fontFamily = Mono,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
