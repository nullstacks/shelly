package com.shelly.app.ui.library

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
) {
    ConstrainedContent(Modifier.statusBarsPadding()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(280.dp),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                WorkspaceTitle("Library", mark = true, horizontalPadding = 0.dp)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LibraryTile("Hosts", hostCount, Icons.Rounded.Dns, ShellColors.Accent, Modifier.weight(1f), onHosts)
                    LibraryTile("SSH keys", keyCount, Icons.Rounded.VpnKey, ShellColors.Lilac, Modifier.weight(1f), onKeys)
                }
            }
            item {
                WorkspaceRow("Snippets", countLabel(snippetCount, "saved command"), Icons.Rounded.DataObject, tint = ShellColors.Lilac, onClick = onSnippets)
            }
            item {
                WorkspaceRow("Known hosts", countLabel(knownCount, "trusted fingerprint"), Icons.Rounded.Fingerprint, onClick = onKnown)
            }
            item {
                WorkspaceRow("Command history", if (historyCount == 0) "Commands you run in a terminal"
                    else countLabel(historyCount, "command"), Icons.Rounded.Terminal, tint = ShellColors.Online, onClick = onCommands)
            }
            item {
                WorkspaceRow("Recent activity", "Review your last connection to each host", Icons.Rounded.History, onClick = onHistory)
            }
        }
    }
}

private fun countLabel(count: Int, noun: String) = "$count $noun" + if (count == 1) "" else "s"

@Composable
private fun LibraryTile(title: String, count: Int, icon: ImageVector, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick, modifier.fillMaxHeight(), shape = CardShape, color = ShellColors.Surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconTile(icon, tint, 40.dp)
                Text(count.toString(), style = MaterialTheme.typography.titleMedium.copy(fontFamily = Mono), color = ShellColors.TextLo)
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
    }
}
