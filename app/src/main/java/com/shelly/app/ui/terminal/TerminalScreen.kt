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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shelly.app.di.ServiceLocator
import com.shelly.app.di.vmFactory
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.components.StatusDot
import com.shelly.app.ui.theme.*

private val TerminalBackground = Color(0xFF0A100E)

@Composable
fun TerminalScreen(hostId: String, onBack: () -> Unit) {
    val repo = ServiceLocator.repo
    val vm: TerminalViewModel = viewModel(factory = vmFactory {
        TerminalViewModel(hostId, repo, ServiceLocator.hostTrust::confirm)
    })
    val hosts by repo.hosts.collectAsStateWithLifecycle()
    val settings by repo.settings.collectAsStateWithLifecycle()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val active by vm.active.collectAsStateWithLifecycle()
    val statuses = tabs.map { tab -> key(tab) { tab.status.collectAsStateWithLifecycle().value } }
    val bridges = tabs.map { tab -> key(tab) { remember { TerminalBridge(tab) } } }
    val selectedIndex = tabs.indexOfFirst { it.id == active }
    val selectedStatus = statuses.getOrNull(selectedIndex)
    val activeBridge = bridges.getOrNull(selectedIndex)
    var picker by remember { mutableStateOf(false) }
    val root = LocalView.current
    val keepAwake = settings.keepAwake && statuses.any { it.connected }
    DisposableEffect(root, keepAwake) {
        val previous = root.keepScreenOn
        if (keepAwake) root.keepScreenOn = true
        onDispose { root.keepScreenOn = previous }
    }

    Column(Modifier.fillMaxSize().background(TerminalBackground).systemBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().background(ShellColors.Ink).padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            LazyRow(Modifier.weight(1f).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(tabs.zip(statuses), key = { (tab, _) -> tab.id }) { (tab, status) ->
                    val label = hosts.firstOrNull { it.id == tab.id }?.label ?: "Host"
                    val isActive = tab.id == active
                    Row(
                        Modifier.clip(ControlShape)
                            .background(if (isActive) ShellColors.AccentSurface else ShellColors.Surface)
                            .selectable(isActive, role = Role.Tab, onClick = { vm.open(tab.id) })
                            .heightIn(min = 38.dp).padding(start = 10.dp, end = if (tabs.size > 1) 1.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        StatusDot(status.connected)
                        Text(label, Modifier.widthIn(max = 135.dp), color = if (isActive) ShellColors.Accent else ShellColors.TextLo,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                        if (tabs.size > 1) {
                            IconButton({ vm.close(tab.id) }, Modifier.size(38.dp)) {
                                Icon(Icons.Rounded.Close, "Close $label", Modifier.size(15.dp))
                            }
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
        }
        selectedStatus?.let { status ->
            Row(
                Modifier.fillMaxWidth().background(ShellColors.Ink).padding(start = 14.dp, end = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusDot(status.connected)
                Text(status.message, Modifier.weight(1f).padding(vertical = 8.dp),
                    color = when {
                        status.connected -> ShellColors.Online
                        status.connecting -> ShellColors.TextLo
                        else -> ShellColors.Danger
                    }, style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono))
                if (!status.connected && !status.connecting) TextButton({ vm.reconnect(active) }) { Text("Reconnect") }
            }
        }
        HorizontalDivider(color = CardBorder)
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            tabs.forEachIndexed { index, tab ->
                key(tab) { TerminalSurface(bridges[index], settings, index == selectedIndex, Modifier.fillMaxSize()) }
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
}

@Composable
private fun ExtraKeys(modifier: Modifier, selected: String, onKey: (String) -> Unit) {
    val keys = listOf("Esc", "Tab", "Ctrl", "Alt", "↑", "↓", "←", "→", "|", "~", "/", "-")
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        items(keys) { label ->
            val active = label == selected
            Box(
                Modifier.clip(ControlShape).background(if (active) ShellColors.Accent else ShellColors.Raised)
                    .border(1.dp, if (active) ShellColors.Accent else CardBorder, ControlShape)
                    .clickable(role = Role.Button) { onKey(label) }.sizeIn(minWidth = 39.dp, minHeight = 41.dp)
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono),
                    color = if (active) ShellColors.Ink else ShellColors.TextHi)
            }
        }
    }
}

