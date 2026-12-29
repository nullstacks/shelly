package com.shelly.app.ui.settings

import com.shelly.app.ui.theme.CardInset
import com.shelly.app.ui.design.*

import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.ShellSwitch
import com.shelly.app.ui.components.ShellyMenu
import com.shelly.app.ui.components.ShellyMenuItem
import com.shelly.app.ui.components.ShellIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.AppSettings
import com.shelly.app.data.ShellRepository
import com.shelly.app.ui.components.LocalDockInset
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.components.ScreenScaffold
import com.shelly.app.ui.components.WorkspaceBack
import com.shelly.app.ui.terminal.ConnectionBarPositionPicker
import com.shelly.app.data.MaxTerminalFont
import com.shelly.app.data.MinTerminalFont
import com.shelly.app.ui.terminal.TerminalFont
import com.shelly.app.ui.terminal.TerminalPalette
import com.shelly.app.ui.terminal.terminalFont
import com.shelly.app.ui.terminal.terminalPalette
import com.shelly.app.ui.terminal.terminalPalettes
import com.shelly.app.ui.theme.ControlShape
import com.shelly.app.ui.theme.DetailTopInset
import com.shelly.app.ui.theme.PageGutter
import com.shelly.app.ui.theme.ShellColors

@Composable
internal fun TerminalAppearanceScreen(repo: ShellRepository, onBack: () -> Unit) {
    val settings by repo.settings.collectAsStateWithLifecycle()
    val selectedTheme = terminalPalette(settings.scheme)
    val selectedFont = terminalFont(settings.fontId)
    val assets = LocalContext.current.assets
    val family = remember(selectedFont, assets) { selectedFont.previewFamily(assets) }
    var error by remember { mutableStateOf<String?>(null) }

    fun update(change: (AppSettings) -> AppSettings) {
        runCatching { repo.updateSettings(change(repo.settings.value)) }
            .onFailure { error = it.message ?: "Could not save terminal appearance." }
    }

    ScreenScaffold("Terminal appearance", compact = true, navigationIcon = { WorkspaceBack(onBack) }) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(144.dp),
            modifier = Modifier.fillMaxSize().selectableGroup(),
            contentPadding = PaddingValues(start = PageGutter, top = DetailTopInset, end = PageGutter, bottom = LocalDockInset.current + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    ConnectionBarPositionPicker(settings.workspace.connectionBarPosition, onSelect = { position ->
                        update { it.copy(workspace = it.workspace.copy(connectionBarPosition = position)) }
                    })
                    SessionPreviewPreference(settings.workspace.sessionPreviews) { on ->
                        update { it.copy(workspace = it.workspace.copy(sessionPreviews = on)) }
                    }
                    FontControls(settings.fontSize, selectedFont, family,
                        onSize = { size -> update { it.copy(fontSize = size) } },
                        onFont = { font -> update { it.copy(fontId = font.id) } },
                    )
                    Column(
                        Modifier.fillMaxWidth().background(selectedTheme.background, ControlShape).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("$ ls", color = selectedTheme.foreground, fontFamily = family, fontSize = settings.fontSize.sp)
                        Text("src/  logs/", color = selectedTheme.green, fontFamily = family, fontSize = settings.fontSize.sp)
                        Row {
                            Text("$ ", color = selectedTheme.foreground, fontFamily = family, fontSize = settings.fontSize.sp)
                            Text("█", color = selectedTheme.cursor, fontFamily = family, fontSize = settings.fontSize.sp)
                        }
                    }
                    Text("Color schemes", Modifier.semantics { heading() },
                        color = ShellColors.TextLo, style = MaterialTheme.typography.titleSmall)
                }
            }
            items(terminalPalettes, key = TerminalPalette::id) { palette ->
                PaletteOption(palette, palette == selectedTheme, family) { update { it.copy(scheme = palette.id) } }
            }
        }
    }
    error?.let { message ->
        ShellyAlert(onDismissRequest = { error = null }, title = { Text("Terminal appearance") },
            text = { Text(message) }, confirmButton = { ShellyTextButton({ error = null }) { Text("OK") } })
    }
}

@Composable
private fun SessionPreviewPreference(enabled: Boolean, onChange: (Boolean) -> Unit) {
    Surface(shape = ControlShape, color = ShellColors.Surface, border = BorderStroke(1.dp, CardBorder)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = CardInset, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Session previews", style = MaterialTheme.typography.titleSmall)
                Text("Show the last visible terminal lines in Sessions. Previews stay on this device.",
                    color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
            }
            ShellSwitch(enabled, onChange, modifier = Modifier.semantics {
                contentDescription = "Session previews"
            })
        }
    }
}

@Composable
private fun FontControls(
    size: Float,
    selected: TerminalFont,
    family: FontFamily,
    onSize: (Float) -> Unit,
    onFont: (TerminalFont) -> Unit,
) {
    BoxWithConstraints {
        if (maxWidth < 336.dp || LocalDensity.current.fontScale >= 1.25f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FontSizeControl(size, onSize)
                FontPicker(selected, family, Modifier.fillMaxWidth(), onFont)
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FontSizeControl(size, onSize)
                FontPicker(selected, family, Modifier.weight(1f), onFont)
            }
        }
    }
}

@Composable
private fun FontSizeControl(size: Float, onSize: (Float) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    if (picking) FontSizeWheel(size.toInt(), MinTerminalFont.toInt()..MaxTerminalFont.toInt(), { picking = false }) {
        onSize(it.toFloat())
        picking = false
    }
    Surface(shape = ControlShape, color = ShellColors.Raised) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShellyIconButton({ onSize((size - 1).coerceAtLeast(MinTerminalFont)) }, enabled = size > MinTerminalFont) {
                ShellIcon(ShellIcons.Remove, "Decrease font size")
            }
            Text("${size.toInt()} sp", Modifier.clickable(onClickLabel = "Choose font size") { picking = true }
                .padding(vertical = 14.dp), style = MaterialTheme.typography.labelLarge, color = ShellColors.Accent,
                fontFamily = FontFamily.Monospace)
            ShellyIconButton({ onSize((size + 1).coerceAtMost(MaxTerminalFont)) }, enabled = size < MaxTerminalFont) {
                ShellIcon(ShellIcons.Add, "Increase font size")
            }
        }
    }
}

@Composable
private fun FontPicker(selected: TerminalFont, family: FontFamily, modifier: Modifier, onFont: (TerminalFont) -> Unit) {
    val assets = LocalContext.current.assets
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        ShellySecondaryButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = ControlShape,
            border = BorderStroke(1.dp, ShellColors.FieldOutline),
            contentPadding = PaddingValues(start = 12.dp, end = 6.dp),
        ) {
            Text(selected.label, Modifier.weight(1f), color = ShellColors.TextHi, fontFamily = family,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            ShellIcon(ShellIcons.ExpandMore, "Choose terminal font", tint = ShellColors.TextLo)
        }
        ShellyMenu(expanded, { expanded = false }) {
            TerminalFont.entries.forEach { font ->
                ShellyMenuItem(
                    text = { Text(font.label, fontFamily = remember(font, assets) { font.previewFamily(assets) }) },
                    onClick = { expanded = false; onFont(font) },
                    trailingIcon = if (font == selected) {
                        { ShellIcon(ShellIcons.Check, "Selected", tint = ShellColors.Accent) }
                    } else null,
                )
            }
        }
    }
}

@Composable
private fun PaletteOption(palette: TerminalPalette, selected: Boolean, family: FontFamily, onClick: () -> Unit) {
    Surface(
        shape = ControlShape,
        color = if (selected) ShellColors.AccentSurface else ShellColors.Surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) ShellColors.Accent else CardBorder),
    ) {
        Column(
            Modifier.fillMaxWidth().clip(ControlShape).selectable(selected, role = Role.RadioButton, onClick = onClick).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().clearAndSetSemantics {}
                    .background(palette.background, ControlShape).padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text("$ ls", color = palette.foreground, fontFamily = family, style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("src/", color = palette.green, fontFamily = family, style = MaterialTheme.typography.labelMedium)
                    Box(Modifier.size(width = 5.dp, height = 11.dp).background(palette.cursor))
                }
            }
            Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(palette.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                if (selected) ShellIcon(ShellIcons.compact(ShellIcons.Check), null, Modifier.size(16.dp), tint = ShellColors.Accent)
            }
        }
    }
}
