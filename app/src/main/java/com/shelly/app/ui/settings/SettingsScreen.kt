package com.shelly.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.BuildConfig
import com.shelly.app.data.AppSettings
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.terminal.terminalFont
import com.shelly.app.ui.terminal.terminalPalette
import com.shelly.app.ui.theme.*

@Composable
fun SettingsScreen(enableBiometric: ((Boolean, String?) -> Unit) -> Unit, onAppearance: () -> Unit) {
    val repo = ServiceLocator.repo
    val settings by repo.settings.collectAsStateWithLifecycle()
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    fun update(change: (AppSettings) -> AppSettings) {
        runCatching { repo.updateSettings(change(repo.settings.value)) }
            .onFailure { error = it.message ?: "Could not save settings." }
    }
    ConstrainedContent(Modifier.statusBarsPadding()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(280.dp),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                WorkspaceTitle("Settings", mark = true, horizontalPadding = 0.dp)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                WorkspaceRow(
                    "Terminal appearance", "${terminalPalette(settings.scheme).label} · ${terminalFont(settings.fontId).label}",
                    Icons.Rounded.Palette, onClick = onAppearance,
                )
            }
            item {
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
                        "Command history", "Save commands you run, encrypted on this device", settings.recordHistory,
                        { enabled -> update { it.copy(recordHistory = enabled) } },
                        icon = Icons.Rounded.History,
                    )
                    SettingDivider()
                    SwitchRow(
                        "Strict host key checking", "Block connections if the server key changes", settings.strictHostKeys,
                        { enabled -> update { it.copy(strictHostKeys = enabled) } },
                        icon = Icons.Rounded.GppGood,
                    )
                }
            }
            item {
                Group("Session behavior") {
                    SwitchRow(
                        "Background sessions", "Stay connected after you leave Shelly, with a notification",
                        settings.backgroundSessions,
                        { enabled -> update { it.copy(backgroundSessions = enabled) } },
                        icon = Icons.Rounded.Layers,
                    )
                    SettingDivider()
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
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Group("About") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        BrandMark(size = 40.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Shelly", style = MaterialTheme.typography.titleMedium)
                            Text("Version ${BuildConfig.VERSION_NAME}", color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                        }
                        TagChip(if (BuildConfig.DEBUG) "Debug build" else "Release")
                    }
                    SettingDivider()
                    Text(
                        "Connections go straight from this device to your servers. Credentials and snippets are encrypted " +
                            "with a key held in Android Keystore.",
                        Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("Settings") },
            text = { Text(message) }, confirmButton = { TextButton({ error = null }) { Text("OK") } })
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        SectionLabel(title, topPadding = 12.dp)
        SurfaceCard(content = content)
    }
}

@Composable
private fun SettingDivider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = CardBorder)
