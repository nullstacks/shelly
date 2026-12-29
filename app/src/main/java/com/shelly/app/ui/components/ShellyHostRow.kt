package com.shelly.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.theme.*

internal fun stackHostActions(width: Int, identity: Int, actions: Int) = identity > width - actions

/** Only the text needs intrinsic measurement. Actions can include popup menus. */
@Composable
internal fun ShellyHostRow(
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    avatar: @Composable () -> Unit,
    compact: Boolean = false,
    metadata: @Composable ColumnScope.() -> Unit = {},
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    if (compact) {
        // Home always reserves the trailing controls, regardless of address length.
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            avatar()
            Spacer(Modifier.width(ItemGap))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail.isNotBlank()) Text(detail, color = ShellColors.TextLo,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                metadata()
            }
            actions?.invoke(this)
        }
        return
    }
    Layout(modifier = modifier.fillMaxWidth(), content = {
        Box { avatar() }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail.isNotBlank()) Text(detail, color = ShellColors.TextLo,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono))
            metadata()
        }
        Row(verticalAlignment = Alignment.CenterVertically) { actions?.invoke(this) }
    }) { children, bounds ->
        val loose = bounds.copy(minWidth = 0, minHeight = 0)
        val icon = children[0].measure(loose)
        val buttons = children[2].measure(loose)
        val start = icon.width + ItemGap.roundToPx()
        val available = (bounds.maxWidth - start).coerceAtLeast(0)
        val end = if (buttons.width == 0) 0 else buttons.width + 4.dp.roundToPx()
        val stack = end > 0 && stackHostActions(available, children[1].maxIntrinsicWidth(Constraints.Infinity), end)
        val label = children[1].measure(loose.copy(maxWidth = if (stack) available else available - end))
        val top = maxOf(icon.height, label.height, if (stack) 0 else buttons.height)
        val height = maxOf(bounds.minHeight, top + if (stack) buttons.height + 4.dp.roundToPx() else 0)
        layout(bounds.maxWidth, height) {
            val center = if (stack) top else height
            icon.placeRelative(0, (center - icon.height) / 2)
            label.placeRelative(start, (center - label.height) / 2)
            buttons.placeRelative(bounds.maxWidth - buttons.width, if (stack) height - buttons.height else (height - buttons.height) / 2)
        }
    }
}
