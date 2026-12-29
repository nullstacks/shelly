package com.shelly.app.ui.hosts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.shelly.app.data.SshKey
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*

private val SshKey.summary get() = "$type · ${if (fingerprint.length > 18) fingerprint.take(17) + "…" else fingerprint}"

/** The key a host signs in with. Tapping it lists the saved keys. A deleted key counts as none chosen. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ShellyKeyField(keys: List<SshKey>, selectedId: String?, manage: () -> Unit, choose: (SshKey) -> Unit) {
    if (keys.isEmpty()) {
        WorkspaceRow("Add an SSH key", "Generate or import a key, then return to this host.", ShellIcons.VpnKey, onClick = manage)
        return
    }
    var open by rememberSaveable { mutableStateOf(false) }
    val chosen = keys.firstOrNull { it.id == selectedId }
    SurfaceCard {
        ShellyListRow(chosen?.name ?: "Choose an SSH key", chosen?.summary,
            Modifier.clickable(role = Role.Button, onClickLabel = "Choose an SSH key") { open = true },
            monospaceDetail = true, titleColor = if (chosen == null) ShellColors.Accent else ShellColors.TextHi,
            leading = { IconTile(ShellIcons.VpnKey, ShellColors.Accent, RowIcon) }) {
            ShellIcon(ShellIcons.ExpandMore, null, tint = ShellColors.TextLo)
        }
    }
    if (open) ShellySheet({ open = false }) {
        ShellyPicker("SSH key", "Search keys", keys, SshKey::id, { key, term ->
            key.name.contains(term, true) || key.type.contains(term, true) || key.fingerprint.contains(term, true)
        }, { open = false }, noMatches = "No matching keys", closeLabel = "Close key picker", firstRow = {
            GroupRow("Manage keys", "Add, import or remove keys", ShellIcons.Tune, tint = ShellColors.TextLo) { open = false; manage() }
        }) { key ->
            val active = key.id == chosen?.id
            ShellyListRow(key.name, key.summary, Modifier.clip(ControlShape)
                .then(if (active) Modifier.background(ShellColors.AccentSurface) else Modifier)
                .selectable(active, role = Role.RadioButton) { open = false; choose(key) },
                monospaceDetail = true, leading = { IconTile(ShellIcons.VpnKey, ShellColors.Accent, RowIcon) }) {
                if (active) ShellIcon(ShellIcons.Check, null, Modifier.size(22.dp), ShellColors.Accent)
            }
        }
    }
}
