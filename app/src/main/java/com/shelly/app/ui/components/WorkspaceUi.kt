package com.shelly.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.theme.*

@Composable
fun WorkspaceTitle(title: String, description: String? = null, mark: Boolean = false, horizontalPadding: Dp = PageGutter) {
    Column(Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            if (mark) BrandMark(size = 34.dp)
        }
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
    Surface(
        onClick, modifier.fillMaxWidth(), shape = CardShape, color = ShellColors.Surface,
        border = BorderStroke(1.dp, CardBorder),
    ) {
        Row(
            Modifier.heightIn(min = 66.dp).padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconTile(icon, tint, 39.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = ShellColors.TextLo)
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
    IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
}

/** Entry point for workspaces that need a saved host. */
@Composable
fun WorkspaceStart(icon: ImageVector, title: String, description: String, action: String, onClick: () -> Unit) {
    val accent = ShellColors.Accent
    SurfaceCard {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.size(width = 168.dp, height = 74.dp), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val step = 12.dp.toPx()
                    for (x in -6..6) for (y in -2..2) {
                        val point = center + androidx.compose.ui.geometry.Offset(x*step,y*step)
                        drawCircle(accent.copy(alpha = .38f - .04f*kotlin.math.abs(x)), 1.3.dp.toPx(), point)
                    }
                    drawCircle(ShellColors.Surface, 31.dp.toPx())
                    drawCircle(accent.copy(alpha = .12f), 30.dp.toPx())
                    drawCircle(accent.copy(alpha = .32f), 30.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                }
                Icon(icon, null, Modifier.size(29.dp), tint = accent)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(description, Modifier.widthIn(max = 310.dp), style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center, color = ShellColors.TextLo)
            Spacer(Modifier.height(2.dp))
            Button(onClick, contentPadding = ActionPadding) { Text(action) }
        }
    }
}
