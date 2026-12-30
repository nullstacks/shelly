package com.shelly.app.ui.local

import com.shelly.app.ui.design.*

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.Host
import com.shelly.app.data.LocalLinux
import com.shelly.app.data.LocalLinuxState
import com.shelly.app.data.readableSize
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

/** Saved hosts plus the local Alpine environment when it is enabled and installed. */
@Composable
internal fun rememberShellHosts(hosts: List<Host>, enabled: Boolean): List<Host> {
    val state by LocalLinux.state.collectAsStateWithLifecycle()
    val ready = enabled && state is LocalLinuxState.Ready
    return remember(hosts, ready) { if (ready) hosts + LocalLinux.host else hosts }
}

@Composable
internal fun LocalLinuxScreen(onOpen: () -> Unit, closeSessions: () -> Unit, back: () -> Unit) {
    val repo = ServiceLocator.repo
    val settings by repo.settings.collectAsStateWithLifecycle()
    val state by LocalLinux.state.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { LocalLinux.measureInstalledSize() }
    val enabled = settings.workspace.localLinux
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun setEnabled(value: Boolean) {
        val current = repo.settings.value
        runCatching { repo.updateSettings(current.copy(workspace = current.workspace.copy(localLinux = value))) }
            .onFailure { error = it.message ?: "Could not save settings." }
        if (!value) closeSessions()
    }

    ConstrainedContent(Modifier.statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = PageGutter - 2.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkspaceBack(back)
                Text("Local Linux", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = PageGutter, end = PageGutter, top = 8.dp, bottom = LocalDockInset.current + 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Intro(state is LocalLinuxState.Ready)
                ShellySection {
                    SwitchRow(
                        "Local terminal", "Show Alpine Linux on Home and in new-tab pickers", enabled,
                        ::setEnabled, icon = ShellIcons.Terminal, enabled = state != LocalLinuxState.Unsupported,
                    )
                }
                Status(
                    state, enabled,
                    install = { if (!enabled) setEnabled(true); LocalLinux.install() },
                    open = onOpen,
                    remove = { confirmRemove = true },
                )
                SectionLabel("Good to know")
                ShellySection {
                    Note(ShellIcons.Lock, "Private to Shelly",
                        "Everything lives in the app's own storage and is deleted with the app. Root here is not device root.")
                    GroupDivider()
                    Note(ShellIcons.Info, "A container, not a VM",
                        "Runs through PRoot. Package tools, scripts and editors work; systemd, Docker and kernel modules don't.")
                    GroupDivider()
                    Note(ShellIcons.Power, "Stops with the tab",
                        "Closing the tab ends its processes. Background sessions keep it running while Shelly is open.")
                }
                Text(
                    "Alpine Linux $Version minirootfs from dl-cdn.alpinelinux.org, verified by SHA-256. " +
                        "PRoot (GPL-2.0) and talloc (LGPL-3.0) are bundled from Termux packages.",
                    Modifier.padding(horizontal = CardInset), color = ShellColors.TextLo,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    if (confirmRemove) ShellyAlert(presentation = Presentation.Destructive,
        onDismissRequest = { confirmRemove = false },
        title = { Text("Remove Alpine Linux?") },
        text = { Text("Open local terminals close, and every package and file inside the environment is deleted.") },
        confirmButton = {
            ShellyTextButton({
                confirmRemove = false
                closeSessions()
                LocalLinux.remove()
            }) { Text("Remove") }
        },
        dismissButton = { ShellyTextButton({ confirmRemove = false }) { Text("Cancel") } },
    )
    error?.let { message ->
        ShellyAlert(onDismissRequest = { error = null }, text = { Text(message) },
            confirmButton = { ShellyTextButton({ error = null }) { Text("OK") } })
    }
}

private const val Version = LocalLinux.Version

@Composable
private fun Intro(installed: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = CardInset), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
        if (installed) IconTile(ShellIcons.Terminal, ShellColors.Online, 52.dp)
        else ShellBuddy(Modifier.size(84.dp, 80.dp), Pose.Linux)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Alpine Linux on this device", style = MaterialTheme.typography.titleMedium)
            Text("A Linux shell with apk packages. No root, no server.", color = ShellColors.TextLo,
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Status(state: LocalLinuxState, enabled: Boolean, install: () -> Unit, open: () -> Unit, remove: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = CardShape, color = ShellColors.Surface, border = BorderStroke(1.dp, CardBorder)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (state) {
                LocalLinuxState.Unsupported -> StatusLine("Not available", "This device's processor isn't supported.",
                    ShellColors.Offline)
                LocalLinuxState.Missing -> {
                    StatusLine("Not installed", "About a 4 MB download and 10 MB on disk.", ShellColors.TextLo)
                    ShellyButton(install, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = CircleShape) {
                        ShellIcon(ShellIcons.compact(ShellIcons.FileDownload), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Download and install")
                    }
                }
                is LocalLinuxState.Working -> {
                    val percent = state.progress?.let { " · ${(it * 100).toInt()}%" }.orEmpty()
                    StatusLine(state.step + "…" + percent, when (state.step) {
                        "Downloading" -> "Fetching Alpine $Version"
                        "Removing" -> "Deleting files"
                        else -> "Setting up the filesystem"
                    }, ShellColors.Amber)
                    if (state.progress != null) ShellyProgress({ state.progress }, Modifier.fillMaxWidth())
                    else ShellyProgress(Modifier.fillMaxWidth())
                    if (state.step != "Removing") ShellySecondaryButton(LocalLinux::cancel, Modifier.fillMaxWidth(), shape = CircleShape) {
                        Text("Cancel")
                    }
                }
                is LocalLinuxState.Ready -> {
                    StatusLine("Installed", "Alpine $Version" + if (state.bytes > 0) " · ${state.bytes.readableSize()}" else "",
                        ShellColors.Online)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShellyButton(open, Modifier.weight(1f).heightIn(min = 48.dp), enabled = enabled, shape = CircleShape) {
                            ShellIcon(ShellIcons.compact(ShellIcons.Prompt), null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open terminal")
                        }
                        ShellySecondaryButton(remove, Modifier.heightIn(min = 52.dp), shape = CircleShape) {
                            Text("Remove", color = ShellColors.Danger)
                        }
                    }
                    if (!enabled) Text("Turn on Local terminal to open it.", color = ShellColors.TextLo,
                        style = MaterialTheme.typography.bodySmall)
                }
                is LocalLinuxState.Failed -> {
                    StatusLine("Install failed", state.message, ShellColors.Danger)
                    ShellyButton(install, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = CircleShape) { Text("Try again") }
                }
            }
        }
    }
}

@Composable
private fun StatusLine(title: String, detail: String, tint: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(Modifier.size(10.dp), shape = CircleShape, color = tint) {}
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Note(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconTile(icon, ShellColors.Sky, 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
        }
    }
}
