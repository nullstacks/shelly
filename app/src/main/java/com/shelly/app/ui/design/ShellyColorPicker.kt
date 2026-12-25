package com.shelly.app.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.theme.ShellColors

/** One circle in [ShellyColorPicker]. [icon] shows while the option is not selected. */
internal class ShellyColorOption(
    val label: String,
    val color: Color,
    val icon: ImageVector? = null,
    val brush: Brush = SolidColor(color),
)

/** Accessible color circles that wrap onto balanced rows when they no longer fit on one. */
@Composable
internal fun ShellyColorPicker(options: List<ShellyColorOption>, index: Int, select: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val columns = if (maxWidth >= 40.dp * options.size) options.size
            else (maxWidth / 48.dp).toInt().coerceIn(1, (options.size + 1) / 2)
        val cell = (maxWidth / columns).coerceAtMost(64.dp)
        Column(Modifier.fillMaxWidth()) {
            for (line in options.withIndex().chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    for ((position, option) in line) {
                        val selected = position == index
                        Box(
                            Modifier.width(cell).height(48.dp).clip(CircleShape)
                                .semantics { contentDescription = option.label }
                                .selectable(selected, role = Role.RadioButton) { select(position) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(40.dp)
                                .then(if (selected) Modifier.border(2.dp, option.color, CircleShape) else Modifier)
                                .padding(5.dp).background(option.brush, CircleShape),
                                contentAlignment = Alignment.Center) {
                                val icon = if (selected) ShellIcons.Check else option.icon
                                if (icon != null) ShellIcon(icon, null, Modifier.size(18.dp), tint = ShellColors.Ink)
                            }
                        }
                    }
                }
            }
        }
    }
}
