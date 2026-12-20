package com.shelly.app.ui.terminal

import com.shelly.app.ui.components.ShellIcon
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Host
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.components.ShellMenu
import com.shelly.app.ui.components.ShellMenuItem
import com.shelly.app.ui.theme.ShellColors

internal enum class WorkspaceTabType { Terminal, Files }
internal data class WorkspaceDockItem(
    val id: String, val title: String, val type: WorkspaceTabType,
    val connected: Boolean = false, val connecting: Boolean = false,
    val subtitle: String = "",
    val compactTitle: String? = null,
) {
    val key: String get() = type.name + ":" + id
}

@Composable
internal fun WorkspaceDockTabs(
    entries: List<WorkspaceDockItem>,
    active: String?,
    onSelect: (WorkspaceDockItem) -> Unit,
    onCloseActive: ((WorkspaceDockItem) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState()
    val index = entries.indexOfFirst { it.key == active }
    LaunchedEffect(index, active, entries.size) {
        if (index >= 0 && list.layoutInfo.visibleItemsInfo.none {
            it.key == active && it.offset >= list.layoutInfo.viewportStartOffset &&
                it.offset + it.size <= list.layoutInfo.viewportEndOffset
        }) list.scrollToItem(index)
    }
    BoxWithConstraints(modifier.heightIn(min = TerminalControlHeight)) {
        val closeFits = maxWidth >= 154.dp
        val labelWidth = (maxWidth - if (closeFits) 66.dp else 36.dp).coerceIn(27.dp, 138.dp)
        LazyRow(Modifier.fillMaxWidth().selectableGroup().testTag("connection-tabs"), state = list,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            items(entries, key = { it.key }) { item ->
                val selected = item.key == active
                val tint = if (selected) ShellColors.Accent else ShellColors.TextLo
                Row(Modifier.heightIn(min = TerminalControlHeight)
                    .selectable(selected, role = Role.Tab) { onSelect(item) }
                    .semantics {
                        if (item.type == WorkspaceTabType.Files) contentDescription =
                            listOf("Files tab", item.title, item.subtitle).filter { it.isNotEmpty() }.joinToString(", ")
                    }
                    .padding(vertical = 6.dp).heightIn(min = 35.dp).clip(TerminalKeyShape)
                    .background(if (selected) ShellColors.AccentSurface else ShellColors.Raised)
                    .border(1.dp, tint.copy(alpha = if (selected) .35f else .1f), TerminalKeyShape)
                    .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.type == WorkspaceTabType.Files)
                        ShellIcon(ShellIcons.FolderOpen, null, Modifier.size(16.dp), tint = ShellColors.Amber)
                    else Box(Modifier.size(8.dp).background(when {
                        item.connected -> ShellColors.Online
                        item.connecting -> ShellColors.Amber
                        else -> ShellColors.Offline
                    }, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
                    val compact = item.compactTitle?.takeIf { title ->
                        entries.count { it.type == WorkspaceTabType.Files && it.compactTitle == title } == 1
                    }
                    Text(compact ?: item.title, Modifier.widthIn(max = labelWidth), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge, color = tint)
                    if (selected && closeFits && onCloseActive != null) {
                        IconButton({ onCloseActive(item) }, Modifier.size(27.dp)) {
                            ShellIcon(ShellIcons.Close, if (item.type == WorkspaceTabType.Files) "Close active files tab" else "Close active session",
                                Modifier.size(15.dp), tint = tint)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NewConnectionButton(onChoice: (WorkspaceTabType) -> Unit, enabled: Boolean = true) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        DockIcon(ShellIcons.Add, "Open new tab", { expanded = true }, enabled = enabled)
        ShellMenu(expanded, { expanded = false }) {
            ShellMenuItem({ Text("New terminal") }, {
                expanded = false
                onChoice(WorkspaceTabType.Terminal)
            }, leadingIcon = { ShellIcon(ShellIcons.Terminal, null) })
            ShellMenuItem({ Text("New files tab") }, {
                expanded = false
                onChoice(WorkspaceTabType.Files)
            }, leadingIcon = { ShellIcon(ShellIcons.FolderOpen, null) })
        }
    }
}

@Composable
internal fun ConnectionHostPicker(
    type: WorkspaceTabType,
    hosts: List<Host>,
    onDismiss: () -> Unit,
    onSelect: (Host) -> Unit,
) = TerminalPicker(
    if (type == WorkspaceTabType.Terminal) "New terminal tab" else "New files tab",
    "Search hosts", hosts, { it.id }, { it.label }, { it.endpoint },
    onDismiss = onDismiss, onSelect = onSelect,
)

@Composable
internal fun FilesConnectionBar(
    entries: List<WorkspaceDockItem>,
    active: String?,
    onBack: () -> Unit,
    canAdd: Boolean,
    onSelect: (WorkspaceDockItem) -> Unit,
    close: (WorkspaceDockItem) -> Unit,
    onNew: (WorkspaceTabType) -> Unit,
) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp)) {
        Surface(Modifier.fillMaxWidth(), color = ShellColors.Surface, shape = TerminalTrayShape,
            border = BorderStroke(1.dp, CardBorder)) {
            Row(Modifier.heightIn(min = TerminalControlHeight).padding(horizontal = 1.dp),
                verticalAlignment = Alignment.CenterVertically) {
                DockIcon(ShellIcons.ArrowBack, "Back to workspace", onBack)
                WorkspaceDockTabs(entries, active, onSelect, close, Modifier.weight(1f))
                NewConnectionButton(onNew, enabled = canAdd)
            }
        }
    }
}
