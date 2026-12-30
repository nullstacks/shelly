package com.shelly.app.ui.terminal

import com.shelly.app.ui.components.ShellyHostPicker

import com.shelly.app.ui.design.*

import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.GlassSurface
import androidx.compose.foundation.background
import androidx.compose.animation.core.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Host
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.components.ShellyMenu
import com.shelly.app.ui.components.ShellyMenuItem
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
        // An item that is scrolled away has no place, so the highlight fades in where it belongs instead.
        val selection = rememberSelection(active)
        LazyRow(Modifier.fillMaxWidth().edgeFade(list).clipToBounds()
            .slidingSelection(selection, ShellColors.AccentSurface, rest = ShellColors.Raised).selectableGroup().testTag("connection-tabs"), state = list,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            items(entries, key = { it.key }) { item ->
                val selected = item.key == active
                val tint = if (selected) ShellColors.Accent else ShellColors.TextLo
                Row(Modifier.animateItem(fadeInSpec = ShellyMotion.tabIn, fadeOutSpec = ShellyMotion.tabOut).heightIn(min = TerminalControlHeight)
                    .selectable(selected, role = Role.Tab) { onSelect(item) }
                    .semantics {
                        if (item.type == WorkspaceTabType.Files) contentDescription =
                            listOf("Files tab", item.title, item.subtitle).filter { it.isNotEmpty() }.joinToString(", ")
                    }
                    .padding(vertical = 3.dp).heightIn(min = 34.dp).selectionItem(selection, item.key).clip(androidx.compose.foundation.shape.CircleShape)
                    .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.type == WorkspaceTabType.Files)
                        ShellIcon(ShellIcons.compact(ShellIcons.FolderOpen), null, Modifier.size(16.dp), tint = ShellColors.Sky)
                    else ConnectionDot(item)
                    val compact = item.compactTitle?.takeIf { title ->
                        entries.count { it.type == WorkspaceTabType.Files && it.compactTitle == title } == 1
                    }
                    Text(compact ?: item.title, Modifier.widthIn(max = labelWidth), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge, color = tint)
                    if (selected && closeFits && onCloseActive != null) {
                        ShellyIconButton({ onCloseActive(item) }, Modifier.size(27.dp)) {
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
private fun ConnectionDot(item: WorkspaceDockItem) {
    val color by animateColorAsState(when {
        item.connected -> ShellColors.Online
        item.connecting -> ShellColors.Amber
        else -> ShellColors.Offline
    }, tween(150), label = "Connection")
    var previous by remember { mutableStateOf(item.connected) }
    val size = remember { Animatable(1f) }
    LaunchedEffect(item.connected) {
        val pulse = !previous && item.connected
        previous = item.connected
        if (pulse) {
            size.animateTo(1.4f, tween(110))
            size.animateTo(1f, tween(160))
        } else size.snapTo(1f)
    }
    Box(Modifier.size(8.dp).graphicsLayer { scaleX = size.value; scaleY = size.value }
        .background(color, androidx.compose.foundation.shape.CircleShape))
}

@Composable
internal fun NewConnectionButton(onChoice: (WorkspaceTabType) -> Unit, enabled: Boolean = true) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        DockIcon(ShellIcons.Add, "Open new tab", { expanded = true }, enabled = enabled)
        ShellyMenu(expanded, { expanded = false }) {
            ShellyMenuItem({ Text("New terminal") }, {
                expanded = false
                onChoice(WorkspaceTabType.Terminal)
            }, leadingIcon = { ShellIcon(ShellIcons.Terminal, null) })
            ShellyMenuItem({ Text("New files tab") }, {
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
) = ShellyHostPicker(
    hosts, null, title = if (type == WorkspaceTabType.Terminal) "New terminal tab" else "New files tab",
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
        GlassSurface(modifier = Modifier.fillMaxWidth(), shape = TerminalBarShape) {
            Row(Modifier.heightIn(min = TerminalControlHeight).padding(horizontal = 1.dp),
                verticalAlignment = Alignment.CenterVertically) {
                DockIcon(ShellIcons.ExpandMore, "Back to workspace", onBack)
                WorkspaceDockTabs(entries, active, onSelect, close, Modifier.weight(1f))
                NewConnectionButton(onNew, enabled = canAdd)
            }
        }
    }
}
