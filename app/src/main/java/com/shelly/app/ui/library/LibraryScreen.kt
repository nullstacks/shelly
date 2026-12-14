package com.shelly.app.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Feature
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

@Composable
fun LibraryScreen(
    hostCount: Int,
    keyCount: Int,
    snippetCount: Int,
    knownCount: Int,
    historyCount: Int,
    onHosts: () -> Unit,
    onKeys: () -> Unit,
    onSnippets: () -> Unit,
    onKnown: () -> Unit,
    onHistory: () -> Unit,
    onCommands: () -> Unit,
    onAssistant: (() -> Unit)?, onAccess:()->Unit={}, onAutomation:()->Unit={},
) {
    val workspace = LocalWorkspace.current
    val tunnels = workspace.shows(Feature.Tunnels)
    ConstrainedContent(Modifier.statusBarsPadding()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(280.dp),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = LocalDockInset.current + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                WorkspaceTitle("Library", mark = true, horizontalPadding = 0.dp)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LibraryTile("Hosts", hostCount, ShellIcons.Dns, ShellColors.Sky, Modifier.weight(1f), onHosts)
                    LibraryTile("SSH keys", keyCount, ShellIcons.VpnKey, ShellColors.Amber, Modifier.weight(1f), onKeys)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LibraryTile("Snippets", snippetCount, ShellIcons.DataObject, ShellColors.Lilac, Modifier.weight(1f), onSnippets)
                    LibraryTile("Known hosts", knownCount, ShellIcons.Fingerprint, ShellColors.Online, Modifier.weight(1f), onKnown)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionLabel("Tools", topPadding = 10.dp, bottomPadding = 0.dp)
            }
            if (workspace.shows(Feature.Automation)) item {
                WorkspaceRow("Automation", "Runbooks and multi-host commands", ShellIcons.PlayCircle, onClick = onAutomation)
            }
            item {
                WorkspaceRow(
                    if (tunnels) "Access & tunnels" else "SSH access",
                    if (tunnels) "Mosh, MFA, keys and forwarding" else "Mosh, MFA and SSH keys",
                    ShellIcons.Route, tint = ShellColors.Sky, onClick = onAccess,
                )
            }
            if (onAssistant != null) item(span = { GridItemSpan(maxLineSpan) }) {
                WorkspaceRow("AI Assistant", "Ask a question or draft a command", ShellIcons.AutoAwesome,
                    tint = ShellColors.Accent, onClick = onAssistant)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionLabel("Activity", topPadding = 14.dp, bottomPadding = 0.dp)
            }
            item {
                WorkspaceRow("Command history", if (historyCount == 0) "Commands you run in a terminal"
                    else countLabel(historyCount, "command"), ShellIcons.Terminal, tint = ShellColors.Online, onClick = onCommands)
            }
            if (workspace.shows(Feature.RecentConnections)) item {
                WorkspaceRow("Recent connections", "Last connection to each host", ShellIcons.History, onClick = onHistory)
            }
        }
    }
}

private fun countLabel(count: Int, noun: String) = "$count $noun" + if (count == 1) "" else "s"

@Composable
private fun LibraryTile(title: String, count: Int, icon: ImageVector, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick, modifier.fillMaxHeight(), shape = CardShape, color = ShellColors.Surface,
        border = BorderStroke(1.dp, tint.copy(alpha = .16f)),
    ) {
        Column(
            Modifier.fillMaxSize().background(
                Brush.linearGradient(listOf(tint.copy(alpha = .14f), tint.copy(alpha = .035f)))
            ).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(28.dp), tint = tint)
                Text(count.toString(), style = MaterialTheme.typography.headlineMedium, color = ShellColors.TextHi)
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
    }
}
