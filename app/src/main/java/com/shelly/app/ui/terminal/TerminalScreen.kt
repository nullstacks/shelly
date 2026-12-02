package com.shelly.app.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.di.ServiceLocator
import com.shelly.app.data.Snippet
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.components.StatusDot
import com.shelly.app.ui.theme.*

private val TerminalBackground = Color(0xFF10151D)

@Composable
fun TerminalScreen(vm: TerminalViewModel, onBack: () -> Unit) {
    val repo = ServiceLocator.repo
    val hosts by repo.hosts.collectAsStateWithLifecycle()
    val settings by repo.settings.collectAsStateWithLifecycle()
    val snippets by repo.snippets.collectAsStateWithLifecycle()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val active by vm.active.collectAsStateWithLifecycle()
    val statuses = tabs.map { tab -> key(tab) { tab.status.collectAsStateWithLifecycle().value } }
    val bridges = tabs.map { tab -> key(tab) { remember { TerminalBridge(tab) } } }
    LaunchedEffect(tabs.isEmpty()) { if (tabs.isEmpty()) onBack() }
    val selectedIndex = tabs.indexOfFirst { it.id == active }
    val visitedTabs = remember { mutableStateListOf<TerminalTab>() }
    LaunchedEffect(tabs, active) {
        visitedTabs.retainAll(tabs.toSet())
        tabs.getOrNull(selectedIndex)?.let { if (it !in visitedTabs) visitedTabs.add(it) }
    }
    val selectedStatus = statuses.getOrNull(selectedIndex)
    val activeBridge = bridges.getOrNull(selectedIndex)
    var picker by remember { mutableStateOf(false) }
    var snippetMenu by remember { mutableStateOf(false) }
    var chosenSnippet by remember(active) { mutableStateOf<Snippet?>(null) }
    val root = LocalView.current
    val keepAwake = settings.keepAwake && statuses.any { it.connected }
    DisposableEffect(root, keepAwake) {
        val previous = root.keepScreenOn
        if (keepAwake) root.keepScreenOn = true
        onDispose { root.keepScreenOn = previous }
    }

    Column(Modifier.fillMaxSize().background(ShellColors.Ink).systemBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            LazyRow(Modifier.weight(1f).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                items(tabs.zip(statuses), key = { (tab, _) -> tab.id }) { (tab, status) ->
                    val label = hosts.firstOrNull { it.id == tab.id }?.label ?: "Host"
                    val isActive = tab.id == active
                    Row(
                        Modifier.clip(ControlShape)
                            .background(if (isActive) ShellColors.AccentSurface else ShellColors.Surface)
                            .selectable(isActive, role = Role.Tab, onClick = { vm.open(tab.id) })
                            .heightIn(min = 40.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SessionIndicator(status)
                        Text(label, Modifier.widthIn(max = 135.dp), color = if (isActive) ShellColors.Accent else ShellColors.TextLo,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            if (snippets.isNotEmpty()) {
                Box {
                    IconButton({ snippetMenu = true }, enabled = selectedStatus?.connected == true) {
                        Icon(Icons.Rounded.Code, "Run a snippet")
                    }
                    DropdownMenu(snippetMenu, { snippetMenu = false }) {
                        snippets.sortedBy { it.title.lowercase() }.forEach { snippet ->
                            DropdownMenuItem({ Text(snippet.title) }, {
                                snippetMenu = false
                                chosenSnippet = snippet
                            })
                        }
                    }
                }
            }
            Box {
                val available = hosts.filter { host -> tabs.none { it.id == host.id } }
                IconButton({ picker = true }, enabled = available.isNotEmpty()) { Icon(Icons.Rounded.Add, "New terminal tab") }
                DropdownMenu(picker, { picker = false }) {
                    available.forEach { host ->
                        DropdownMenuItem({ Text(host.label) }, { picker = false; vm.open(host.id) })
                    }
                }
            }
            active?.let { id ->
                val label = hosts.firstOrNull { it.id == id }?.label ?: "host"
                IconButton({ vm.close(id) }) {
                    Icon(Icons.Rounded.Close, "Close session for $label")
                }
            }
        }
        if (selectedStatus != null && !selectedStatus.connected) {
            ConnectionBanner(selectedStatus) { active?.let(vm::reconnect) }
        }
        HorizontalDivider(color = CardBorder)
        Box(Modifier.weight(1f).fillMaxWidth().background(TerminalBackground).clipToBounds()) {
            tabs.forEachIndexed { index, tab ->
                if (index == selectedIndex || tab in visitedTabs) {
                    key(tab) { TerminalSurface(bridges[index], settings, index == selectedIndex, Modifier.fillMaxSize()) }
                }
            }
            if (activeBridge?.awayFromBottom == true) {
                FilledTonalIconButton(
                    activeBridge::latestOutput,
                    Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp),
                ) {
                    Icon(Icons.Rounded.VerticalAlignBottom, "Jump to latest output")
                }
            }
        }
        if (activeBridge != null) {
            val haptic = LocalHapticFeedback.current
            HorizontalDivider(color = CardBorder)
            Row(Modifier.fillMaxWidth().background(ShellColors.Surface), verticalAlignment = Alignment.CenterVertically) {
                ExtraKeys(Modifier.weight(1f), activeBridge.modifier) {
                    if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    activeBridge.key(it)
                }
                IconButton(activeBridge::keyboard) { Icon(Icons.Rounded.Keyboard, "Show keyboard", tint = ShellColors.Accent) }
            }
        }
    }
    chosenSnippet?.let { snippet ->
        AlertDialog(
            onDismissRequest = { chosenSnippet = null },
            title = { Text("Run ${snippet.title}?") },
            text = { Text(snippet.command, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                maxLines = 8, overflow = TextOverflow.Ellipsis) },
            confirmButton = { TextButton({
                tabs.getOrNull(selectedIndex)?.input((snippet.command.replace("\r\n", "\n").trimEnd() + "\r").toByteArray())
                chosenSnippet = null
            }, enabled = selectedStatus?.connected == true) { Text("Run") } },
            dismissButton = { TextButton({ chosenSnippet = null }) { Text("Cancel") } },
        )
    }

}

/** Spinner while connecting, otherwise the presence dot. Fixed size so tabs do not jump when state changes. */
@Composable
private fun SessionIndicator(status: TerminalStatus) {
    Box(Modifier.size(12.dp), contentAlignment = Alignment.Center) {
        if (status.connecting) CircularProgressIndicator(Modifier.size(12.dp), color = ShellColors.TextLo, strokeWidth = 2.dp)
        else StatusDot(status.connected)
    }
}

@Composable
private fun ConnectionBanner(status: TerminalStatus, onReconnect: () -> Unit) {
    val tint = when {
        status.connected -> ShellColors.Online
        status.connecting -> ShellColors.TextLo
        else -> ShellColors.Danger
    }
    Row(
        Modifier.fillMaxWidth().background(tint.copy(alpha = .10f)).heightIn(min = 40.dp)
            .padding(start = 16.dp, end = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SessionIndicator(status)
        Text(status.message, Modifier.weight(1f).padding(vertical = 8.dp), color = tint,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono))
        if (!status.connected && !status.connecting) TextButton(onReconnect) { Text("Reconnect") }
    }
}

private val KeyGroups = listOf(
    listOf("Esc", "Tab", "Ctrl", "Alt"),
    listOf("↑", "↓", "←", "→"),
    listOf("|", "~", "/", "-"),
)

@Composable
private fun ExtraKeys(modifier: Modifier, selected: String, onKey: (String) -> Unit) {
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        KeyGroups.forEachIndexed { index, group ->
            if (index > 0) item {
                Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(24.dp).background(CardBorder))
            }
            items(group) { label -> KeyCap(label, label == selected, onKey) }
        }
    }
}

/** Visual key is 40dp; the touch target around it is the full 48dp row. */
@Composable
private fun KeyCap(label: String, active: Boolean, onKey: (String) -> Unit) {
    Box(
        Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clickable(role = Role.Button) { onKey(label) }
            .padding(horizontal = 2.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp).clip(ControlShape)
                .background(if (active) ShellColors.Accent else ShellColors.Raised)
                .border(1.dp, if (active) ShellColors.Accent else CardBorder, ControlShape)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono),
                color = if (active) ShellColors.Ink else ShellColors.TextHi)
        }
    }
}
