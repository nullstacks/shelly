package com.shelly.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
    // The brand mark lives on Home; repeating it on every tab only adds noise, so [mark] is ignored.
    Column(Modifier.fillMaxWidth().padding(start = horizontalPadding + 4.dp, end = horizontalPadding, top = 24.dp, bottom = 12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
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
        WorkspaceRowContent(title, detail, icon, tint)
    }
}

/** A navigation row inside a [ListGroup]: it shares the group's surface and only owns its ripple. */
@Composable
fun GroupRow(
    title: String,
    detail: String?,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = ShellColors.Accent,
    trailing: String? = null,
    onClick: () -> Unit,
) {
    Box(modifier.fillMaxWidth().clickable(onClick = onClick)) {
        WorkspaceRowContent(title, detail, icon, tint, trailing)
    }
}

@Composable
private fun WorkspaceRowContent(title: String, detail: String?, icon: ImageVector, tint: Color, trailing: String? = null) {
    Row(
        Modifier.heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconTile(icon, tint, 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelLarge, color = ShellColors.TextLo, maxLines = 1)
        ShellIcon(ShellIcons.KeyboardArrowRight, null, Modifier.size(20.dp), tint = ShellColors.TextLo.copy(alpha = .7f))
    }
}

@Composable
internal fun WorkspaceEmpty(icon: ImageVector, title: String, description: String, modifier: Modifier = Modifier) =
    EmptyWorkspaceContent(title, description, modifier) { IconTile(icon, ShellColors.Accent, 56.dp) }

@Composable
internal fun WorkspaceEmpty(pose: Pose, title: String, description: String, modifier: Modifier = Modifier) =
    EmptyWorkspaceContent(title, description, modifier) { ShellBuddy(Modifier.size(84.dp, 76.dp), pose) }

@Composable
private fun EmptyWorkspaceContent(title: String, description: String, modifier: Modifier, illustration: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        illustration()
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(description, Modifier.widthIn(max = 300.dp), color = ShellColors.TextLo,
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}

@Composable
fun WorkspaceBack(onBack: () -> Unit) {
    IconButton(onBack) { ShellIcon(ShellIcons.ArrowBack, "Back") { ClassicIcons.navigateBack } }
}

/** Entry point for workspaces that need a saved host. */
@Composable
internal fun WorkspaceStart(pose: Pose, title: String, description: String, action: String, onClick: () -> Unit) {
    SurfaceCard {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ShellBuddy(Modifier.size(96.dp, 88.dp), pose)
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(description, Modifier.widthIn(max = 310.dp), style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center, color = ShellColors.TextLo)
            Spacer(Modifier.height(2.dp))
            PrimaryAction(action, ShellIcons.Add, onClick)
        }
    }
}
