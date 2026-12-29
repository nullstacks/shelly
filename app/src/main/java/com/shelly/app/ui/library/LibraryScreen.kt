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
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
            item {
                ShellySection(title = "Tools") {
                    if (workspace.shows(Feature.Automation)) {
                        GroupRow("Automation", "Runbooks and multi-host commands", ShellIcons.PlayCircle, onClick = onAutomation)
                        GroupDivider()
                    }
                    GroupRow(
                        if (tunnels) "Access & tunnels" else "SSH access",
                        if (tunnels) "MFA, proxies, keys and forwarding" else "MFA, proxies and SSH keys",
                        ShellIcons.Route, tint = ShellColors.Sky, onClick = onAccess,
                    )
                    if (onAssistant != null) {
                        GroupDivider()
                        GroupRow("AI Assistant", "Ask a question or open a past chat", ShellIcons.Assistant,
                            tint = ShellColors.Lilac, onClick = onAssistant)
                    }
                }
            }
            item {
                ShellySection(title = "Activity") {
                    GroupRow("Command history", if (historyCount == 0) "Commands you run in a terminal"
                        else countLabel(historyCount, "command"), ShellIcons.Terminal, tint = ShellColors.Online, onClick = onCommands)
                    if (workspace.shows(Feature.RecentConnections)) {
                        GroupDivider()
                        GroupRow("Recent connections", "Last connection to each host", ShellIcons.History, onClick = onHistory)
                    }
                }
            }
        }
    }
}

private fun countLabel(count: Int, noun: String) = "$count $noun" + if (count == 1) "" else "s"

@Composable
private fun LibraryTile(title: String, count: Int, icon: ImageVector, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick, modifier.fillMaxHeight(), shape = CardShape, color = ShellColors.Surface,
        border = BorderStroke(androidx.compose.ui.unit.Dp.Hairline, CardBorder),
    ) {
        Column(
            Modifier.fillMaxSize().padding(CardInset),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                IconTile(icon, tint, CardIcon)
                Text(count.toString(), style = MaterialTheme.typography.headlineSmall, color = ShellColors.TextHi)
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = ShellColors.TextHi)
        }
    }
}
