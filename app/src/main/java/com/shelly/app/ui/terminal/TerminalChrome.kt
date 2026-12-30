package com.shelly.app.ui.terminal

import com.shelly.app.ui.design.*

import com.shelly.app.ui.components.ShellIcon
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.shelly.app.data.ConnectionBarPosition
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.theme.ShellColors

internal val TerminalTrayShape = RoundedCornerShape(20.dp)
/** The 34dp buttons sit 3dp inside the bars on every side, and the corners follow them. */
internal val TerminalBarShape = RoundedCornerShape(16.dp)
internal val TerminalKeyShape = RoundedCornerShape(12.dp)
/** Halves of one box: the bottom connection bar above, the shortcut rail below. */
internal val JoinedTopShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
internal val JoinedBottomShape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)

/**
 * Keep each slot in a fixed composition group. Moving the connection bar only changes measured
 * placement, never the shell, its WebView, the tab strip scroll state, or the shortcut tray.
 */
@Composable
internal fun TerminalChrome(
    position: ConnectionBarPosition,
    modifier: Modifier = Modifier,
    connectionBar: @Composable () -> Unit,
    viewport: @Composable () -> Unit,
    shortcuts: @Composable () -> Unit,
) {
    val top = position == ConnectionBarPosition.Top
    Layout(
        modifier = modifier.semantics { isTraversalGroup = true },
        content = {
            Box(Modifier.testTag("terminal-connection-bar").semantics {
                isTraversalGroup = true
                traversalIndex = if (top) 0f else 1f
            }) { connectionBar() }
            Box(Modifier.testTag("terminal-viewport").semantics {
                isTraversalGroup = true
                traversalIndex = if (top) 1f else 0f
            }) { viewport() }
            Box(Modifier.testTag("terminal-shortcuts").semantics {
                isTraversalGroup = true
                traversalIndex = 2f
            }) { shortcuts() }
        },
    ) { items, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        fun bounds(h: Int) = Constraints(minWidth = width, maxWidth = width, maxHeight = h)
        val controls = items[0].measure(bounds(height))
        val remaining = (height - controls.height).coerceAtLeast(0)
        // When the IME or the expanded tray consumes space, reserve most of the remaining
        // height for output. The compact shortcut row stays on-screen when there is room.
        val trayLimit = maxOf((TerminalControlHeight + 6.dp).roundToPx(), (remaining * .46f).toInt()).coerceAtMost(remaining)
        val tray = items[2].measure(bounds(trayLimit))
        val output = items[1].measure(Constraints.fixed(width, remaining - tray.height))
        layout(width, height) {
            if (top) {
                controls.placeRelative(0, 0)
                output.placeRelative(0, controls.height)
            } else {
                output.placeRelative(0, 0)
                controls.placeRelative(0, output.height)
            }
            tray.placeRelative(0, controls.height + output.height)
        }
    }
}

/** Narrow slots keep the buttons close together. The full bar height stays tappable. */
internal val DockSlotWidth = 38.dp

@Composable
internal fun DockIcon(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = ShellColors.TextLo,
    highlighted: Boolean = false,
    enabled: Boolean = true,
) {
    ShellyTooltip(label) {
        ShellyIconButton(onClick, modifier.size(DockSlotWidth, TerminalControlHeight), enabled = enabled) {
            Box(
                Modifier.size(34.dp).clip(TerminalKeyShape)
                    .background(if (highlighted) ShellColors.AccentSurface else ShellColors.Raised),
                contentAlignment = Alignment.Center,
            ) {
                ShellIcon(ShellIcons.compact(icon), label, Modifier.size(18.dp), tint = if (enabled) tint else tint.copy(alpha = .45f))
            }
        }
    }
}

@Composable
internal fun ConnectionBarPositionPicker(
    position: ConnectionBarPosition,
    onSelect: (ConnectionBarPosition) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxWidth(), color = ShellColors.Surface,
        shape = TerminalTrayShape, border = BorderStroke(1.dp, CardBorder)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Connection bar position", Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleSmall, color = ShellColors.TextHi)
            val selection = rememberSelection(position)
            Row(Modifier.fillMaxWidth().selectableGroup().clip(TerminalKeyShape)
                .background(ShellColors.Ink).padding(3.dp).slidingSelection(selection, ShellColors.AccentSurface, TerminalKeyShape),
                horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (option in ConnectionBarPosition.entries) {
                    val active = option == position
                    Row(
                        Modifier.weight(1f).heightIn(min = 44.dp).selectionItem(selection, option).clip(TerminalKeyShape)
                            .selectable(active, role = Role.RadioButton, onClick = { onSelect(option) })
                            .padding(horizontal = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                        val tint = if (active) ShellColors.Accent else ShellColors.TextLo
                        ShellIcon(if (option == ConnectionBarPosition.Top) ShellIcons.VerticalAlignTop
                            else ShellIcons.VerticalAlignBottom, null, Modifier.size(17.dp), tint = tint)
                        Text(option.name, style = MaterialTheme.typography.labelLarge, color = tint)
                    }
                }
            }
        }
    }
}

/** A compact state tile; Sessions can include a clipped, local excerpt of this shell. */
@Composable
internal fun SessionStateTile(status: TerminalStatus, scheme: String, modifier: Modifier = Modifier, preview: String = "") {
    val theme = terminalPalette(scheme)
    val since by produceState(0L, status.connectedAt, status.connected) {
        if (status.connectedAt > 0 && status.connected) {
            while (true) {
                value = (android.os.SystemClock.elapsedRealtime() - status.connectedAt).coerceAtLeast(0) / 60_000
                delay(15_000)
            }
        }
    }
    val age = when {
        since < 1 -> ""
        since < 60 -> " · $since min"
        since < 24 * 60 -> " · ${since / 60} h"
        else -> " · ${since / (24 * 60)} d"
    }
    val state = when {
        status.connected -> "Connected$age"
        status.connecting -> "Connecting…"
        else -> "Disconnected"
    }
    Surface(modifier.fillMaxWidth(), color = theme.background, shape = TerminalTrayShape,
        border = BorderStroke(1.dp, theme.foreground.copy(alpha = .12f))) {
        Column {
            if (preview.isNotEmpty()) {
                TerminalPreviewText(preview, theme)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = theme.foreground.copy(alpha = .12f))
            }
            Row(Modifier.fillMaxWidth().heightIn(min = if (preview.isEmpty()) 50.dp else 34.dp)
                .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShellIcon(ShellIcons.compact(ShellIcons.Terminal), null, Modifier.size(17.dp),
                    tint = if (status.connected) theme.green else theme.foreground)
                Text("SSH", color = theme.foreground, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Text(state, color = if (status.connected) theme.green else theme.foreground,
                    style = MaterialTheme.typography.labelMedium, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}
