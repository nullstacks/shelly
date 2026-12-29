package com.shelly.app.ui.hosts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Host
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

/** The way from this phone to the host being edited, with room for one jump host. */
@Composable
internal fun ShellyRouteCard(
    jump: Host?, candidates: List<Host>, jumpsThrough: Host?, target: String, choose: (Host) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    SurfaceCard {
        Stop("This device", null, "Start", before = false) { Marker(ShellIcons.Home, ShellColors.TextLo) }
        GroupDivider()
        val change = Modifier.clickable(role = Role.Button, onClickLabel = "Choose a jump host") { open = true }
        if (jump == null) Stop("Choose a jump host", null, null, change, tint = ShellColors.Accent) {
            Marker(ShellIcons.Add, ShellColors.Accent)
        } else Stop(jump.label, jump.endpoint + jumpsThrough?.let { "\nReached through ${it.label}" }.orEmpty(), "Change", change,
            trailingTint = ShellColors.Accent) { OsAvatar(jump.displayOs, RowIcon) }
        GroupDivider()
        Stop("This host", target, "Target", after = false) { Marker(ShellIcons.Dns, ShellColors.Online) }
    }
    if (open) ShellyHostPicker(candidates, jump?.id, { open = false }, "Jump host") {
        open = false
        choose(it)
    }
}

@Composable
private fun Stop(
    title: String, detail: String?, trailing: String?, modifier: Modifier = Modifier,
    before: Boolean = true, after: Boolean = true, tint: Color = ShellColors.TextHi,
    trailingTint: Color = ShellColors.TextLo, marker: @Composable () -> Unit,
) {
    val line = ShellColors.TextLo.copy(.45f)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp).drawBehind {
            val inset = (CardInset + RowIcon / 2).toPx()
            val x = if (rtl) size.width - inset else inset
            val gap = (RowIcon / 2).toPx()
            if (before) drawLine(line, Offset(x, 0f), Offset(x, size.height / 2 - gap), 1.5.dp.toPx())
            if (after) drawLine(line, Offset(x, size.height / 2 + gap), Offset(x, size.height), 1.5.dp.toPx())
        }.padding(horizontal = CardInset, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap),
    ) {
        marker()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = tint)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), color = ShellColors.TextLo)
        }
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelMedium, color = trailingTint)
    }
}

@Composable
private fun Marker(icon: ImageVector, tint: Color) {
    Box(Modifier.size(RowIcon).background(tint.copy(.12f), CircleShape).border(BorderStroke(1.dp, tint.copy(.5f)), CircleShape),
        contentAlignment = Alignment.Center) { ShellIcon(icon, null, Modifier.size(20.dp), tint) }
}
