package com.shelly.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Host
import com.shelly.app.ui.theme.*

/** Preserve Material's focus, anchor placement, scrolling and dismissal across every popup. */
@Composable
internal fun ShellMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(24.dp),
        containerColor = ShellColors.Surface,
        tonalElevation = 0.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, CardBorder),
        modifier = Modifier.widthIn(min = 184.dp),
        content = content,
    )
}

@Composable
internal fun ShellMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    DropdownMenuItem(
        text = { ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() } },
        onClick = onClick,
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        modifier = modifier.padding(horizontal = 6.dp).clip(ControlShape),
        contentPadding = PaddingValues(horizontal = 12.dp),
        colors =
            MenuDefaults.itemColors(
                textColor = ShellColors.TextHi,
                leadingIconColor = ShellColors.TextLo,
                trailingIconColor = ShellColors.Accent,
            ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HostPicker(
    hosts: List<Host>,
    selectedId: String?,
    dismiss: () -> Unit,
    select: (Host) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ShellColors.Surface,
        contentColor = ShellColors.TextHi,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = ShellColors.FieldOutline) },
    ) {
        HostChoices(hosts, selectedId, dismiss, select)
    }
}

@Composable
internal fun HostChoices(
    hosts: List<Host>,
    selectedId: String?,
    dismiss: () -> Unit,
    select: (Host) -> Unit,
) {
    var search by remember { mutableStateOf("") }
    val matches =
        remember(hosts, search) {
            hosts
                .filter {
                    it.label.contains(search.trim(), true) ||
                        it.endpoint.contains(search.trim(), true)
                }
                .sortedWith(
                    compareByDescending<Host> { it.favorite }.thenBy { it.label.lowercase() }
                )
        }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Select a host",
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            IconButton(dismiss) { ShellIcon(ShellIcons.Close, "Close host picker") }
        }
        SearchField(search, { search = it }, "Search hosts", compact = true)
        LazyColumn(
            Modifier.fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(max = 420.dp)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (matches.isEmpty())
                item {
                    WorkspaceEmpty(
                        ShellIcons.SearchOff,
                        "No matching hosts",
                        "Try a name, address or username.",
                    )
                }
            items(matches, key = { it.id }) { host ->
                val active = host.id == selectedId
                Surface(
                    shape = CardShape,
                    color = if (active) ShellColors.AccentSurface else ShellColors.Ink,
                    border = if (active) BorderStroke(1.dp, ShellColors.Accent.copy(.42f)) else null,
                ) {
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(active, role = Role.RadioButton) { select(host) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OsAvatar(host.os, 40.dp)
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    host.label,
                                    Modifier.weight(1f, fill = false),
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (host.favorite)
                                    ShellIcon(
                                        ShellIcons.PushPin,
                                        "Pinned",
                                        Modifier.padding(start = 6.dp).size(16.dp),
                                        ShellColors.Amber,
                                    )
                            }
                            Text(
                                host.endpoint,
                                style = MaterialTheme.typography.bodySmall,
                                color = ShellColors.TextLo,
                            )
                        }
                        if (active)
                            Surface(shape = CircleShape, color = ShellColors.Accent) {
                                ShellIcon(
                                    ShellIcons.Check,
                                    null,
                                    Modifier.padding(5.dp).size(16.dp),
                                    ShellColors.Ink,
                                )
                            }
                    }
                }
            }
        }
    }
}
