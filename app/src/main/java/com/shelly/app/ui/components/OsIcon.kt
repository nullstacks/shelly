package com.shelly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shelly.app.data.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*

internal object IconTokens {
    val tile = RoundedCornerShape(27)
    const val brandScale = .66f
    const val badgeScale = .51f
}

internal fun OsType.symbol() = when (this) {
    OsType.UBUNTU -> BrandIcons.ubuntu to 0xFFE95420
    OsType.DEBIAN -> BrandIcons.debian to 0xFFA80030
    OsType.ARCH -> BrandIcons.archlinux to 0xFF1275AB
    OsType.FEDORA -> BrandIcons.fedora to 0xFF294172
    OsType.KALI -> BrandIcons.kalilinux to 0xFF4169B1
    OsType.ALPINE -> BrandIcons.alpinelinux to 0xFF0D597F
    OsType.RASPI -> BrandIcons.raspberrypi to 0xFFC51A4A
    OsType.MINT -> BrandIcons.linuxmint to 0xFF39814A
    OsType.CENTOS -> BrandIcons.centos to 0xFF692D85
    OsType.ROCKY -> BrandIcons.rockylinux to 0xFF087454
    OsType.ALMA -> BrandIcons.almalinux to 0xFF13283D
    OsType.RHEL -> BrandIcons.redhat to 0xFFD40000
    OsType.SUSE -> BrandIcons.opensuse to 0xFF5FBA36
    OsType.LINUX -> BrandIcons.linux to 0xFFF8CA38
    OsType.MACOS -> BrandIcons.macos to 0xFF48484A
    OsType.WINDOWS -> BrandIcons.windows11 to 0xFF0078D4
    OsType.FREEBSD -> BrandIcons.freebsd to 0xFFAB2B28
    OsType.AUTO -> ShellIcons.Refresh to 0xFF007AFF
    OsType.UNKNOWN -> ShellIcons.Dns to 0xFF596579
}

@Composable
internal fun OsIcon(os: OsType, size: Dp) {
    val (symbol, rgb) = os.symbol()
    val color = Color(rgb)
    Box(Modifier.size(size).background(color, IconTokens.tile), contentAlignment = Alignment.Center) {
        ShellIcon(symbol, null, Modifier.size(size * IconTokens.brandScale),
            if (color.luminance() > .42f) Color.Black else Color.White)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SystemPicker(host: Host, pick: (OsType) -> Unit) {
    var open by rememberSaveable(host.id) { mutableStateOf(false) }
    val auto = host.os == OsType.AUTO
    val detail = if (auto) host.detectedOs?.label ?: "Detect on next trusted SSH connection" else "Manual selection"
    SurfaceCard {
        ShellyListRow(host.os.label, detail, Modifier.clickable(role = Role.Button) { open = true },
            leading = { OsAvatar(if (auto && host.detectedOs == null) OsType.AUTO else host.displayOs, 36.dp) }) {
            ShellIcon(ShellIcons.ExpandMore, "Choose operating system", tint = ShellColors.TextLo)
        }
    }
    if (open) ShellySheet({ open = false }) {
        ShellyPicker("Operating system", "Search systems", OsType.entries, { it.name },
            { os, term -> os.label.contains(term, true) || os.name.contains(term, true) }, { open = false }) { os ->
            val selected = host.os == os
            ShellyListRow(os.label, if (os == OsType.AUTO) "Read system details after SSH sign-in" else null,
                Modifier.selectable(selected, role = Role.RadioButton) { open = false; pick(os) },
                leading = { OsAvatar(os, 34.dp) }) {
                if (selected) ShellIcon(ShellIcons.Check, null, tint = ShellColors.Accent)
            }
        }
    }
}
