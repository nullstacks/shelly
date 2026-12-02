package com.shelly.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.BuildConfig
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
    ConstrainedContent(Modifier.statusBarsPadding()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            WorkspaceTitle("Settings", "Terminal appearance and device security.", mark = true)
            Group("Security") {
                SwitchRow(
                    "Biometric unlock", "Require device unlock when Shelly opens", settings.biometric,
                    { enable ->
                        if (!enable) update { it.copy(biometric = false) }
                        else enableBiometric { success, message ->
                            if (success) update { it.copy(biometric = true) } else error = message
                        }
                    },
                    icon = Icons.Rounded.Fingerprint,
                )
                SettingDivider()
                SwitchRow(
                    "Strict host key checking", "Block connections if the server key changes", settings.strictHostKeys,
                    { enabled -> update { it.copy(strictHostKeys = enabled) } },
                    icon = Icons.Rounded.GppGood,
                )
            }
            Group("Terminal appearance") {
                SettingRow(Icons.Rounded.TextFields, "Font size", null) {
                    Text("${fontSize.toInt()} sp", style = MaterialTheme.typography.labelLarge.copy(fontFamily = Mono), color = ShellColors.Accent)
                }
                Slider(
                    fontSize, { fontSize = it }, valueRange = 10f..22f, steps = 11,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    onValueChangeFinished = { update { it.copy(fontSize = fontSize) } },
                )
                val selected = terminalPalettes.firstOrNull { it.name == settings.scheme } ?: terminalPalettes.first()
                Box(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().background(selected.background, ControlShape).padding(16.dp),
                ) {
                    Text("$ ls -la", color = selected.foreground, fontFamily = Mono, fontSize = fontSize.sp)
                }
                Spacer(Modifier.height(16.dp))
                SettingDivider()
                SettingRow(Icons.Rounded.Palette, "Color scheme", null) {}
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp).selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    terminalPalettes.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                SwitchRow(
                    "Keep screen on", "While a session is open", settings.keepAwake,
                    { enabled -> update { it.copy(keepAwake = enabled) } },
                    icon = Icons.Rounded.LightMode,
                )
                SettingDivider()
                SwitchRow(
                    "Haptic feedback", "Vibrate on terminal shortcut taps", settings.haptics,
                    { enabled -> update { it.copy(haptics = enabled) } },
                    icon = Icons.Rounded.Vibration,
                )
            }
            Group("About") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    BrandMark(size = 40.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Shelly", style = MaterialTheme.typography.titleMedium)
                        Text("Version ${BuildConfig.VERSION_NAME}", color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("Settings") },
            text = { Text(message) }, confirmButton = { TextButton({ error = null }) { Text("OK") } })
    }
}

private data class Palette(val name: String, val background: Color, val foreground: Color)

private val terminalPalettes = listOf(
    Palette("Midnight", Color(0xFF10151D), Color(0xFFDFE9FA)),
    Palette("Solarized", Color(0xFF002B36), Color(0xFF93A1A1)),
    Palette("Dracula", Color(0xFF282A36), Color(0xFFF8F8F2)),
    Palette("Paper", Color(0xFFF8F5ED), Color(0xFF242421)),
)

@Composable
private fun PaletteOption(palette: Palette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier, shape = ControlShape, color = if (selected) ShellColors.AccentSurface else ShellColors.Ink,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) ShellColors.Accent else ShellColors.FieldOutline),
    ) {
        Column(
            Modifier.clip(ControlShape).selectable(selected, role = Role.RadioButton, onClick = onClick).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier.fillMaxWidth().height(40.dp).background(palette.background, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text("$ ls", color = palette.foreground, style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono))
            }
            Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(palette.name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = ShellColors.Accent)
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    SectionLabel(title, Modifier.padding(horizontal = PageGutter + 4.dp))
    SurfaceCard(Modifier.padding(horizontal = PageGutter), content)
}

@Composable
private fun SettingDivider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = CardBorder)

@Composable
private fun SettingRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String?, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconTile(icon, ShellColors.Accent)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) Text(subtitle, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
        }
        trailing()
    }
}
