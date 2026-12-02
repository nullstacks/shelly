package com.shelly.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.AppSettings
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

@Composable
fun SettingsScreen(enableBiometric: ((Boolean, String?) -> Unit) -> Unit) {
    val repo = ServiceLocator.repo
    val settings by repo.settings.collectAsStateWithLifecycle()
    var fontSize by remember(settings.fontSize) { mutableFloatStateOf(settings.fontSize) }
    var error by remember { mutableStateOf<String?>(null) }
    fun update(change: (AppSettings) -> AppSettings) {
        runCatching { repo.updateSettings(change(repo.settings.value)) }
            .onFailure { error = it.message ?: "Could not save settings." }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
        ScreenHeader("Settings", "Security and terminal preferences")
        Group("Security") {
            SettingRow(Icons.Rounded.Fingerprint, "Biometric unlock", "Require device unlock when Shelly opens") {
                SettingsSwitch(settings.biometric, { enable ->
                    if (!enable) update { it.copy(biometric = false) }
                    else enableBiometric { success, message ->
                        if (success) update { it.copy(biometric = true) } else error = message
                    }
                })
            }
            SettingDivider()
            SettingRow(Icons.Rounded.GppGood, "Strict host key checking", "Block connections if the server key changes") {
                SettingsSwitch(settings.strictHostKeys, { enabled -> update { it.copy(strictHostKeys = enabled) } })
            }
        }
        Group("Terminal appearance") {
            SettingRow(Icons.Rounded.TextFields, "Font size", null) {
                Text("${fontSize.toInt()} sp", style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono), color = ShellColors.Accent)
            }
            Slider(fontSize, { fontSize = it }, valueRange = 10f..22f, modifier = Modifier.padding(horizontal = 18.dp),
                onValueChangeFinished = { update { it.copy(fontSize = fontSize) } })
            val selected = terminalPalettes.firstOrNull { it.name == settings.scheme } ?: terminalPalettes.first()
            Box(Modifier.padding(horizontal = 14.dp).fillMaxWidth().background(selected.background, ControlShape).padding(14.dp)) {
                Text("$ ls -la", color = selected.foreground, fontFamily = Mono, fontSize = fontSize.sp)
            }
            Spacer(Modifier.height(14.dp))
            SettingDivider()
            SettingRow(Icons.Rounded.Palette, "Color scheme", null) {}
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                terminalPalettes.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { palette ->
                            PaletteOption(palette, palette.name == settings.scheme, Modifier.weight(1f)) {
                                update { it.copy(scheme = palette.name) }
                            }
                        }
                    }
                }
            }
        }
        Group("Session behavior") {
            SettingRow(Icons.Rounded.LightMode, "Keep screen on", "While a session is open") {
                SettingsSwitch(settings.keepAwake, { enabled -> update { it.copy(keepAwake = enabled) } })
            }
            SettingDivider()
            SettingRow(Icons.Rounded.Vibration, "Haptic feedback", "Vibrate on terminal shortcut taps") {
                SettingsSwitch(settings.haptics, { enabled -> update { it.copy(haptics = enabled) } })
            }
        }
        Group("About") {
            SettingRow(Icons.Rounded.Info, "Shelly", "Version 0.1.0") {}
        }
    }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("Settings") },
            text = { Text(message) }, confirmButton = { TextButton({ error = null }) { Text("OK") } })
    }
}

private data class Palette(val name: String, val background: Color, val foreground: Color)

private val terminalPalettes = listOf(
    Palette("Midnight", Color(0xFF0A100E), Color(0xFFD9ECE1)),
    Palette("Solarized", Color(0xFF002B36), Color(0xFF93A1A1)),
    Palette("Dracula", Color(0xFF282A36), Color(0xFFF8F8F2)),
    Palette("Paper", Color(0xFFF8F5ED), Color(0xFF242421)),
)

@Composable
private fun PaletteOption(palette: Palette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(modifier, shape = ControlShape, color = if (selected) ShellColors.AccentSurface else ShellColors.Ink,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) ShellColors.Online else CardBorder)) {
        Row(
            Modifier.clip(ControlShape).selectable(selected, role = Role.RadioButton, onClick = onClick)
                .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(Modifier.size(22.dp).background(palette.background, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                Box(Modifier.size(8.dp).background(palette.foreground, androidx.compose.foundation.shape.CircleShape))
            }
            Text(palette.name, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), tint = ShellColors.Accent)
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    SectionLabel(title.uppercase(java.util.Locale.ROOT), Modifier.padding(horizontal = PageGutter))
    SurfaceCard(Modifier.padding(horizontal = PageGutter), content)
}

@Composable
private fun SettingsSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(
        checked, onChange, colors = SwitchDefaults.colors(
            uncheckedThumbColor = ShellColors.TextLo,
            uncheckedTrackColor = ShellColors.Raised,
            uncheckedBorderColor = ShellColors.Offline,
        ),
    )
}

@Composable
private fun SettingDivider() = HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = CardBorder)

@Composable
private fun SettingRow(icon: ImageVector, title: String, subtitle: String?, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        IconTile(icon, ShellColors.Accent, 36.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) Text(subtitle, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
        }
        trailing()
    }
}

