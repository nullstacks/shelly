package com.shelly.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.BuildConfig
import com.shelly.app.data.AppSettings
import com.shelly.app.data.IconStyle
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.terminal.terminalFont
import com.shelly.app.ui.terminal.terminalPalette
import com.shelly.app.ui.theme.*

@Composable
fun SettingsScreen(enableBiometric: ((Boolean, String?) -> Unit) -> Unit, aiStatus: String, onAssistant: () -> Unit, onBackup: () -> Unit, onFeatures: () -> Unit, onBackground: () -> Unit, onLocalLinux: () -> Unit = {}, onAppearance: () -> Unit) {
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
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = LocalDockInset.current + 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                WorkspaceTitle("Settings", mark = true, horizontalPadding = 0.dp)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                AppearancePicker(settings, onBackground,
                    onTheme = { mode -> update { it.copy(appearance = mode) } },
                    onAccent = { accent -> update { it.copy(accent = accent.name) } },
                    onIcons = { style -> update { it.copy(iconStyle = style) } },
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                ListGroup(title = "General") {
                    GroupRow(
                        "Features & navigation", "Tabs, shortcuts and tool defaults",
                        ShellIcons.Tune, onClick = onFeatures,
                    )
                    GroupDivider()
                    GroupRow(
                        "Terminal appearance", "${terminalPalette(settings.scheme).label} · ${terminalFont(settings.fontId).label}",
                        ShellIcons.Palette, tint = ShellColors.Sky, onClick = onAppearance,
                    )
                    GroupDivider()
                    GroupRow(
                        "Local Linux",
                        when (val linux = com.shelly.app.data.LocalLinux.state.collectAsStateWithLifecycle().value) {
                            is com.shelly.app.data.LocalLinuxState.Ready -> if (settings.workspace.localLinux) "Alpine · On" else "Alpine · Off"
                            is com.shelly.app.data.LocalLinuxState.Working -> linux.step + "…"
                            com.shelly.app.data.LocalLinuxState.Unsupported -> "Not available on this device"
                            else -> "Run Alpine Linux on this device"
                        },
                        ShellIcons.Terminal, tint = ShellColors.Online, onClick = onLocalLinux,
                    )
                    GroupDivider()
                    GroupRow("AI Assistant", aiStatus, ShellIcons.AutoAwesome, tint = ShellColors.Lilac,
                        onClick = onAssistant)
                    GroupDivider()
                    GroupRow("Backup & restore", "Encrypted archives and recovery", ShellIcons.Backup,
                        tint = ShellColors.Amber, onClick = onBackup)
                }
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
                        icon = ShellIcons.Fingerprint,
                    )
                    SettingDivider()
                    SwitchRow(
                        "Command history", "Save commands you run, encrypted on this device", settings.recordHistory,
                        { enabled -> update { it.copy(recordHistory = enabled) } },
                        icon = ShellIcons.History,
                    )
                    SettingDivider()
                    SwitchRow(
                        "Strict host key checking", "Block connections if the server key changes", settings.strictHostKeys,
                        { enabled -> update { it.copy(strictHostKeys = enabled) } },
                        icon = ShellIcons.GppGood,
                    )
                }
            }
            item {
                Group("Session behavior") {
                    SwitchRow(
                        "Background sessions", "Stay connected after you leave Shelly, with a notification",
                        settings.backgroundSessions,
                        { enabled -> update { it.copy(backgroundSessions = enabled) } },
                        icon = ShellIcons.Layers,
                    )
                    SettingDivider()
                    SwitchRow(
                        "Keep screen on", "While a session is open", settings.keepAwake,
                        { enabled -> update { it.copy(keepAwake = enabled) } },
                        icon = ShellIcons.LightMode,
                    )
                    SettingDivider()
                    SwitchRow(
                        "Haptic feedback", "Vibrate on terminal shortcut taps", settings.haptics,
                        { enabled -> update { it.copy(haptics = enabled) } },
                        icon = ShellIcons.Vibration,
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
internal fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    ListGroup(title = title, content = content)
}

@Composable
internal fun SettingDivider() = GroupDivider()

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun AppearancePicker(settings: AppSettings, onBackground: () -> Unit, onTheme: (String) -> Unit, onAccent: (AppAccent) -> Unit, onIcons: (IconStyle) -> Unit) {
    val palette = ShellColors
    val wallpaper = wallpaperScheme(palette.dark)
    val current = AppAccent.from(settings.accent).let {
        if (it == AppAccent.Wallpaper && wallpaper == null) AppAccent.Violet else it
    }
    SurfaceCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            BoxWithConstraints {
                val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                val large = maxWidth < 276.dp * scale
                FlowRow(
                    Modifier.fillMaxWidth().background(palette.Ink, ControlShape).padding(4.dp).selectableGroup(),
                    maxItemsInEachRow = if (maxWidth < 192.dp * scale) 1 else 3,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for ((label, icon) in listOf("System" to ShellIcons.System, "Light" to ShellIcons.LightMode, "Dark" to ShellIcons.Moon)) {
                        val active = label == settings.appearance
                        val tint = if (active) palette.Accent else palette.TextLo
                        val item = Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.extraSmall)
                            .background(if (active) palette.AccentSurface else androidx.compose.ui.graphics.Color.Transparent)
                            .selectable(active, role = Role.RadioButton) { onTheme(label) }
                        Row(item, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            if (!large) {
                                ShellIcon(icon, null, Modifier.size(16.dp), tint)
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(label, color = tint, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("App accent", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(current.name, color = palette.Accent, style = MaterialTheme.typography.labelLarge)
            }
            val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360
            FlowRow(
                Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween,
                maxItemsInEachRow = if (narrow && wallpaper != null) 3 else 6,
            ) {
                val options = AppAccent.entries.filter { it != AppAccent.Wallpaper || wallpaper != null }
                for (accent in options) {
                    val selected = accent == current
                    val color = if (accent == AppAccent.Wallpaper) wallpaper!!.primary
                        else if (palette.dark) accent.color else accent.light
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .semantics { contentDescription = accent.name }
                            .selectable(selected, role = Role.RadioButton) { onAccent(accent) }
                            .padding(2.dp)
                            .then(if (selected) Modifier.border(2.dp, color, CircleShape) else Modifier)
                            .padding(5.dp).background(color, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected || accent == AppAccent.Wallpaper)
                            ShellIcon(if (selected) ShellIcons.Check else ShellIcons.Wallpaper, null,
                                Modifier.size(20.dp), tint = palette.Ink)
                    }
                }
            }
            IconStylePicker(settings.iconStyle, onIcons)
             BackgroundLink(settings, onBackground)
        }
    }
}

 @Composable
 @OptIn(ExperimentalLayoutApi::class)
 private fun IconStylePicker(current: IconStyle, onChange: (IconStyle) -> Unit) {
     val palette = ShellColors
     BoxWithConstraints(Modifier.fillMaxWidth()) {
         val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
         val inline = maxWidth >= 296.dp * scale
         val stack = maxWidth < 208.dp * scale
         Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
             if (!inline) Text("Icon style", style = MaterialTheme.typography.titleSmall)
             Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                 if (inline) {
                     Text("Icon style", style = MaterialTheme.typography.titleSmall)
                     Spacer(Modifier.width(12.dp))
                 }
                 FlowRow(
                     Modifier.weight(1f).background(palette.Ink, ControlShape).padding(4.dp).selectableGroup(),
                     maxItemsInEachRow = if (stack) 1 else 2,
                     horizontalArrangement = Arrangement.spacedBy(4.dp),
                     verticalArrangement = Arrangement.spacedBy(4.dp),
                 ) {
                     for (style in IconStyle.entries) {
                         val selected = current == style
                         val tint = if (selected) palette.Accent else palette.TextLo
                         Row(
                             Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.extraSmall)
                                 .background(if (selected) palette.AccentSurface else androidx.compose.ui.graphics.Color.Transparent)
                                 .selectable(selected, role = Role.RadioButton) { onChange(style) },
                             horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                             verticalAlignment = Alignment.CenterVertically,
                         ) {
                             ShellIcon(ShellIcons.FolderOpen, null, Modifier.size(20.dp), tint, style)
                             Text(style.name, color = tint, style = MaterialTheme.typography.labelLarge)
                         }
                     }
                 }
             }
         }
     }
 }
