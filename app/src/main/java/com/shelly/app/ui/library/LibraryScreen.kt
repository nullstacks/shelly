package com.shelly.app.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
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
                    LibraryTile("Hosts", hostCount, Icons.Rounded.Dns, ShellColors.Sky, Modifier.weight(1f), onHosts)
                    LibraryTile("SSH keys", keyCount, Icons.Rounded.VpnKey, ShellColors.Amber, Modifier.weight(1f), onKeys)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LibraryTile("Snippets", snippetCount, Icons.Rounded.DataObject, ShellColors.Lilac, Modifier.weight(1f), onSnippets)
                    LibraryTile("Known hosts", knownCount, Icons.Rounded.Fingerprint, ShellColors.Online, Modifier.weight(1f), onKnown)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionLabel("Tools", topPadding = 10.dp, bottomPadding = 0.dp)
            }
            item {WorkspaceRow("Automation","Runbooks and multi-host commands",Icons.Rounded.PlayCircle,onClick=onAutomation)}
            item {WorkspaceRow("Access & tunnels","Mosh, MFA, keys and forwarding",Icons.Rounded.Route,tint=ShellColors.Sky,onClick=onAccess)}
            if (onAssistant != null) item(span = { GridItemSpan(maxLineSpan) }) {
                WorkspaceRow("AI Assistant", "Ask a question or draft a command", Icons.Rounded.AutoAwesome,
                    tint = ShellColors.Accent, onClick = onAssistant)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionLabel("Activity", topPadding = 14.dp, bottomPadding = 0.dp)
            }
            item {
                WorkspaceRow("Command history", if (historyCount == 0) "Commands you run in a terminal"
                    else countLabel(historyCount, "command"), Icons.Rounded.Terminal, tint = ShellColors.Online, onClick = onCommands)
            }
            item {
                WorkspaceRow("Recent connections", "Last connection to each host", Icons.Rounded.History, onClick = onHistory)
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
            Modifier.fillMaxSize().background(Brush.linearGradient(listOf(tint.copy(alpha = .08f), Color.Transparent)))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconTile(icon, tint, 36.dp)
                Text(count.toString(), style = MaterialTheme.typography.headlineSmall, color = tint)
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
    }
}
