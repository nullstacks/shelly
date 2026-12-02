package com.shelly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.theme.*

@Composable
fun WorkspaceTitle(title: String, description: String? = null, mark: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(top = 12.dp, bottom = 20.dp)) {
        if (mark) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrandMark(size = 26.dp)
                Text("Shelly", style = MaterialTheme.typography.labelLarge, color = ShellColors.TextLo)
            }
            Spacer(Modifier.height(21.dp))
        }
        Text(title, style = MaterialTheme.typography.headlineLarge)
        if (description != null) {
            Spacer(Modifier.height(5.dp))
            Text(description, style = MaterialTheme.typography.bodyMedium, color = ShellColors.TextLo)
        }
    }
}

@Composable
fun WorkspaceRow(
    title: String,
    detail: String?,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = ShellColors.Accent,
    onClick: () -> Unit,
) {
    Surface(onClick, modifier.fillMaxWidth(), shape = CardShape, color = ShellColors.Surface) {
        Row(
            Modifier.heightIn(min = 66.dp).padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconTile(icon, tint, 39.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.NorthEast, null, Modifier.size(18.dp), tint = ShellColors.TextLo)
        }
    }
}

@Composable
fun WorkspaceEmpty(icon: ImageVector, title: String, description: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        IconTile(icon, ShellColors.Accent, 56.dp)
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(description, Modifier.widthIn(max = 300.dp), color = ShellColors.TextLo,
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}

@Composable
fun WorkspaceBack(onBack: () -> Unit) {
    IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
}
