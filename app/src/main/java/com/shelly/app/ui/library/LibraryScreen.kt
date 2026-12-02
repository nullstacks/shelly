package com.shelly.app.ui.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
    onHosts: () -> Unit,
    onKeys: () -> Unit,
    onSnippets: () -> Unit,
    onKnown: () -> Unit,
    onHistory: () -> Unit,
) {
    ConstrainedContent(Modifier.statusBarsPadding()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            WorkspaceTitle("Library", "Manage saved servers, SSH keys, and commands.", mark = true)
            Row(
                Modifier.padding(horizontal = PageGutter).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LibraryTile("Hosts", hostCount, Icons.Rounded.Dns, ShellColors.Accent, Modifier.weight(1f), onHosts)
                LibraryTile("SSH keys", keyCount, Icons.Rounded.VpnKey, ShellColors.Lilac, Modifier.weight(1f), onKeys)
            }
            SectionLabel("Workspace", Modifier.padding(horizontal = PageGutter))
            Column(
                Modifier.padding(horizontal = PageGutter),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WorkspaceRow("Snippets", countLabel(snippetCount, "saved command"), Icons.Rounded.DataObject, tint = ShellColors.Lilac, onClick = onSnippets)
                WorkspaceRow("Known hosts", countLabel(knownCount, "trusted fingerprint"), Icons.Rounded.Fingerprint, onClick = onKnown)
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
