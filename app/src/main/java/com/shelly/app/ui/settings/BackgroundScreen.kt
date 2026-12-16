package com.shelly.app.ui.settings

import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.AppBackground
import com.shelly.app.data.AppSettings
import com.shelly.app.data.ShellRepository
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import kotlin.math.roundToInt

@Composable
internal fun BackgroundLink(settings: AppSettings, open: () -> Unit) {
    val shape = MaterialTheme.shapes.small
    Row(
        Modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button, onClick = open).heightIn(min = 54.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (settings.background == AppBackground.Default) IconTile(ShellIcons.Wallpaper, ShellColors.Accent, 36.dp)
        else Box(Modifier.size(36.dp).clip(RoundedCornerShape(32)).border(1.dp, CardBorder, RoundedCornerShape(32))) {
            BackgroundArt(settings.background, 100, Modifier.matchParentSize(), swatch = true)
        }
        Column(Modifier.weight(1f)) {
            Text("App background", style = MaterialTheme.typography.titleMedium)
            Text(settings.background.label, style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = ShellColors.TextLo)
    }
}

@Composable
internal fun BackgroundScreen(
    repo: ShellRepository,
    draft: MutableState<Int?>,
    back: () -> Unit,
) {
    val settings by repo.settings.collectAsStateWithLifecycle()
    val current = settings.background
    var preview by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    fun save(change: (AppSettings) -> AppSettings) {
        runCatching { repo.updateSettings(change(repo.settings.value)) }.onFailure { error = true }
        draft.value = null
    }
    BackHandler(preview) { preview = false }
    if (preview) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.BottomCenter) {
            FilledTonalButton({ preview = false }) {
                Icon(ShellIcons.FullscreenExit, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Close preview")
            }
        }
        return
    }
    ConstrainedContent(Modifier.statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WorkspaceBack(back)
                Text("App background", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton({ preview = true }) { Icon(ShellIcons.Fullscreen, "Preview background") }
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll).navigationBarsPadding()
                    .padding(start = PageGutter, end = PageGutter, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
                    val scale = LocalDensity.current.fontScale
                    val count = when {
                        maxWidth >= 480.dp * scale -> 3
                        maxWidth >= 246.dp * scale -> 2
                        else -> 1
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (row in AppBackground.entries.chunked(count)) {
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                for (style in row) {
                                    BackgroundTile(style, style == current, Modifier.weight(1f).fillMaxHeight()) {
                                        if (style != current) save { it.copy(background = style) }
                                    }
                                }
                            }
                        }
                    }
                }
                if (current != AppBackground.Default) {
                    val intensity = draft.value ?: settings.backgroundIntensity
                    SurfaceCard {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Intensity", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                Text("$intensity%", style = MaterialTheme.typography.labelLarge, color = ShellColors.Accent)
                            }
                            Slider(
                                value = intensity.toFloat(),
                                onValueChange = { draft.value = it.roundToInt() },
                                onValueChangeFinished = { save { it.copy(backgroundIntensity = draft.value ?: intensity) } },
                                valueRange = 10f..100f,
                                modifier = Modifier.semantics { contentDescription = "Background intensity" },
                            )
                        }
                    }
                }
                Text("Your terminal and file previews keep their own colors.",
                    style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
            }
        }
    }
    if (error) AlertDialog(
        onDismissRequest = { error = false },
        title = { Text("Could not save background") },
        text = { Text("Your previous background is still selected.") },
        confirmButton = { TextButton({ error = false }) { Text("OK") } },
    )
}

@Composable
private fun BackgroundTile(style: AppBackground, selected: Boolean, modifier: Modifier, choose: () -> Unit) {
    Surface(
        modifier.clip(CardShape).selectable(selected, role = Role.RadioButton, onClick = choose),
        shape = CardShape,
        color = if (selected) ShellColors.AccentSurface else ShellColors.Surface,
        border = if (selected) BorderStroke(2.dp, ShellColors.Accent) else BorderStroke(1.dp, CardBorder),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(102.dp).clipToBounds()) {
                BackgroundArt(style, 100, Modifier.matchParentSize(), swatch = true)
                if (selected) Box(
                    Modifier.align(Alignment.TopEnd).padding(10.dp).size(26.dp)
                        .background(ShellColors.Accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(ShellIcons.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
            Text(style.label, Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                style = MaterialTheme.typography.labelLarge, color = if (selected) ShellColors.Accent else ShellColors.TextHi)
        }
    }
}
