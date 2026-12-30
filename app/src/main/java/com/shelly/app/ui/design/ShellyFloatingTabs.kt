package com.shelly.app.ui.design

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.GlassSurface
import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.theme.ShellColors

/** Room to leave at the end of a list, so that its last row can scroll clear of [ShellyFloatingTabs]. */
internal val FloatingTabsSpace = 76.dp

/** Pages of a panel, as icons in a pill that floats over them. Each label is read aloud and shown on a long press. */
@Composable
internal fun ShellyFloatingTabs(tabs: List<Pair<ImageVector, String>>, index: Int, modifier: Modifier = Modifier, select: (Int) -> Unit) {
    val selection = rememberSelection(index)
    GlassSurface(modifier.widthIn(max = 68.dp * tabs.size + 8.dp), CircleShape) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(4.dp).selectableGroup()) {
            val width = maxWidth / tabs.size
            Row(Modifier.slidingSelection(selection)) {
                tabs.forEachIndexed { position, (icon, label) ->
                    ShellyTooltip(label) {
                        Box(Modifier.size(width, 48.dp).selectionItem(selection, position).clip(CircleShape).selectable(index == position, role = Role.Tab) { select(position) }, contentAlignment = Alignment.Center) {
                            ShellIcon(icon, label, Modifier.size(22.dp), if (index == position) ShellColors.TextHi else ShellColors.TextLo)
                        }
                    }
                }
            }
        }
    }
}
