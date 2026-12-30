package com.shelly.app.ui.settings

import com.shelly.app.ui.design.*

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
import com.shelly.app.data.BackgroundColor
import com.shelly.app.data.PatternSize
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
        if (settings.background == AppBackground.Default && settings.backgroundColor == BackgroundColor.Original) IconTile(ShellIcons.Wallpaper, ShellColors.Accent, 36.dp)
        else Box(Modifier.size(36.dp).clip(RoundedCornerShape(32)).border(1.dp, CardBorder, RoundedCornerShape(32))) {
            BackgroundArt(settings.background, 100, Modifier.matchParentSize(), swatch = true,
                color = settings.backgroundColor, size = settings.patternSize)
        }
        Column(Modifier.weight(1f)) {
            Text("App background", style = MaterialTheme.typography.titleMedium)
            val color = settings.backgroundColor.takeIf { it != BackgroundColor.Original }?.let { " · ${it.label}" }.orEmpty()
            Text(settings.background.label + color, style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
        }
        ShellIcon(ShellIcons.KeyboardArrowRight, null, tint = ShellColors.TextLo)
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
            ShellySecondaryButton({ preview = false }) {
                ShellIcon(ShellIcons.FullscreenExit, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Close preview")
            }
        }
        return
    }
    ConstrainedContent(Modifier.statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = PageGutter - 2.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WorkspaceBack(back)
                Text("App background", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                ShellyFloatingBar { ShellyIconButton({ preview = true }) { ShellIcon(ShellIcons.Fullscreen, "Preview background") } }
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
                                    BackgroundTile(style, settings, style == current, Modifier.weight(1f).fillMaxHeight()) {
                                        if (style != current) save {
                                            // Leaving the plain default starts with art that suits the theme.
                                            val color = if (it.background == AppBackground.Default &&
                                                it.backgroundColor == BackgroundColor.Original) BackgroundColor.Theme
                                                else it.backgroundColor
                                            it.copy(background = style, backgroundColor = color)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                val colors = BackgroundColor.entries
                SurfaceCard {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Color", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(settings.backgroundColor.label, style = MaterialTheme.typography.labelLarge, color = ShellColors.Accent)
                        }
                        ShellyColorPicker(colors.map { colorOption(it) }, colors.indexOf(settings.backgroundColor)) { index ->
                            save { it.copy(backgroundColor = colors[index]) }
                        }
                    }
                }
                if (current.patterned) SurfaceCard {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Pattern size", style = MaterialTheme.typography.titleMedium)
                        ShellySegments(PatternSize.entries.map { it.label }, settings.patternSize.ordinal) { index ->
                            save { it.copy(patternSize = PatternSize.entries[index]) }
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
                            ShellySlider(
                                value = intensity.toFloat(),
                                onValueChange = { draft.value = it.roundToInt() },
                                onValueChangeFinished = { save { it.copy(backgroundIntensity = draft.value ?: intensity) } },
                                valueRange = 10f..100f,
                                modifier = Modifier.semantics { contentDescription = "Background intensity" },
                            )
                        }
                    }
                }
                val initial = if (current == AppBackground.Default) BackgroundColor.Original else BackgroundColor.Theme
                if (settings.backgroundColor != initial || settings.patternSize != PatternSize.Medium ||
                    settings.backgroundIntensity != AppBackground.InitialIntensity) {
                    ShellyTextButton({
                        save { it.copy(backgroundColor = initial, patternSize = PatternSize.Medium,
                            backgroundIntensity = AppBackground.InitialIntensity) }
                    }, Modifier.align(Alignment.CenterHorizontally)) { Text("Reset adjustments") }
                }
                Text("Your terminal and file previews keep their own colors.",
                    style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
            }
        }
    }
    if (error) ShellyAlert(
        onDismissRequest = { error = false },
        title = { Text("Could not save background") },
        text = { Text("Your previous background is still selected.") },
        confirmButton = { ShellyTextButton({ error = false }) { Text("OK") } },
    )
}

@Composable
private fun colorOption(color: BackgroundColor): ShellyColorOption = when (color) {
    BackgroundColor.Theme -> ShellyColorOption(color.label, ShellColors.Accent, ShellIcons.Palette)
    BackgroundColor.Original -> ShellyColorOption(color.label, ShellColors.Lilac, brush = androidx.compose.ui.graphics.Brush.sweepGradient(
        listOf(AppAccent.Sky, AppAccent.Violet, AppAccent.Rose, AppAccent.Peach, AppAccent.Sky)
            .map { if (ShellColors.dark) it.color else it.light }))
    else -> AppAccent.from(color.name).let { ShellyColorOption(color.label, if (ShellColors.dark) it.color else it.light) }
}

@Composable
private fun BackgroundTile(style: AppBackground, settings: AppSettings, selected: Boolean, modifier: Modifier, choose: () -> Unit) {
    Surface(
        modifier.clip(CardShape).selectable(selected, role = Role.RadioButton, onClick = choose),
        shape = CardShape,
        color = if (selected) ShellColors.AccentSurface else ShellColors.Surface,
        border = if (selected) BorderStroke(2.dp, ShellColors.Accent) else BorderStroke(1.dp, CardBorder),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(102.dp).clipToBounds()) {
                // Show what choosing this tile would apply, including the switch away from the plain default.
                val color = if (settings.background == AppBackground.Default && style != AppBackground.Default &&
                    settings.backgroundColor == BackgroundColor.Original) BackgroundColor.Theme else settings.backgroundColor
                BackgroundArt(style, if (selected) settings.backgroundIntensity else 100, Modifier.matchParentSize(), swatch = true, color = color, size = settings.patternSize)
                if (selected) Box(
                    Modifier.align(Alignment.TopEnd).padding(10.dp).size(26.dp)
                        .background(ShellColors.Accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    ShellIcon(ShellIcons.compact(ShellIcons.Check), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
            Text(style.label, Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                style = MaterialTheme.typography.labelLarge, color = if (selected) ShellColors.Accent else ShellColors.TextHi)
        }
    }
}
