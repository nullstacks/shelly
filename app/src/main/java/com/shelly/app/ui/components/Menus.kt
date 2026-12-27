package com.shelly.app.ui.components

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.shape.CircleShape

import com.shelly.app.ui.design.*

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.theme.*

/** Preserve Material's focus, anchor placement, scrolling and dismissal across every popup. */
@Composable
internal fun ShellyMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: androidx.compose.ui.window.PopupProperties = androidx.compose.ui.window.PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(23.dp),
        containerColor = ShellColors.Surface.copy(alpha = if (LocalSolidControls.current) 1f else .965f),
        properties = properties,
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(androidx.compose.ui.unit.Dp.Hairline, CardBorder),
        modifier = modifier.widthIn(min = 212.dp, max = 360.dp),
        content = content,
    )
}

@Composable
internal fun ShellyMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    DropdownMenuItem(
        text = { ProvideTextStyle(MaterialTheme.typography.bodyLarge) { text() } },
        onClick = onClick,
        enabled = enabled,
        leadingIcon = trailingIcon,
        trailingIcon = leadingIcon,
        modifier = modifier.padding(horizontal = 6.dp).clip(ControlShape),
        contentPadding = PaddingValues(horizontal = 10.dp),
        colors =
            MenuDefaults.itemColors(
                textColor = ShellColors.TextHi,
                leadingIconColor = ShellColors.Accent,
                trailingIconColor = ShellColors.TextHi,
            ),
    )
}

@Composable
internal fun ChoiceMenu(
    choice: String,
    options: List<String>,
    icon: ImageVector,
    label: String,
    /** Drops the outline and fill for use inside a card. */
    quiet: Boolean = false,
    select: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            { expanded = true },
            shape = CircleShape,
            color = if (quiet) androidx.compose.ui.graphics.Color.Transparent else ShellColors.Surface,
            contentColor = ShellColors.TextHi,
            border = if (quiet) null else BorderStroke(1.dp, CardBorder),
        ) {
            Row(
                Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ShellIcon(ShellIcons.compact(icon), label, Modifier.size(18.dp), ShellColors.Accent)
                Text(choice, style = MaterialTheme.typography.labelLarge)
                ShellIcon(ShellIcons.compact(ShellIcons.ExpandMore), null, Modifier.size(16.dp))
            }
        }
        ShellyMenu(expanded, { expanded = false }) {
            Text(
                label,
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = ShellColors.TextLo,
            )
            for (option in options) ShellyMenuItem(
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
