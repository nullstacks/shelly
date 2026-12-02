package com.shelly.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shelly.app.R
import com.shelly.app.data.OsType
import com.shelly.app.ui.theme.*

val CardBorder = ShellColors.Outline.copy(alpha = .78f)

@Composable
fun StatusDot(online: Boolean) {
    Box(
        Modifier.size(7.dp).background(if (online) ShellColors.Online else ShellColors.Offline, CircleShape),
    )
}

@Composable
fun OsAvatar(os: OsType, size: Dp = 42.dp) {
    val icon = when (os) {
        OsType.UBUNTU -> Icons.Rounded.Dns
        OsType.DEBIAN -> Icons.Rounded.Storage
        OsType.LINUX -> Icons.Rounded.Terminal
        OsType.MACOS -> Icons.Rounded.LaptopMac
        OsType.WINDOWS -> Icons.Rounded.DesktopWindows
        OsType.RASPI -> Icons.Rounded.Memory
    }
    IconTile(icon, os.tint, size)
}

@Composable
fun IconTile(icon: ImageVector, tint: Color, size: Dp = 40.dp) {
    Box(Modifier.size(size).background(tint.copy(alpha = .10f), ControlShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * .52f))
    }
}

@Composable
fun TagChip(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelMedium, color = ShellColors.TextLo, maxLines = 1,
        modifier = Modifier.background(ShellColors.Raised, ControlShape).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
fun BrandMark(modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.ic_shelly), contentDescription = null, modifier.size(34.dp))
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = PageGutter)) {
        Row(Modifier.padding(top = 12.dp, bottom = 23.dp), verticalAlignment = Alignment.CenterVertically) {
            BrandMark()
            Spacer(Modifier.width(10.dp))
            Text("Shelly", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(16.dp))
            HorizontalDivider(Modifier.weight(1f), color = CardBorder)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.headlineLarge)
                if (subtitle != null) Text(subtitle, color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
            }
            trailing()
        }
        Spacer(Modifier.height(19.dp))
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier.padding(top = 16.dp, bottom = 9.dp), color = ShellColors.TextLo,
        style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono, letterSpacing = .6.sp),
    )
}

@Composable
fun SurfaceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = CardShape, color = ShellColors.Surface, border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder)) {
        Column(content = content)
    }
}

@Composable
fun PrimaryAction(label: String, icon: ImageVector, onClick: () -> Unit, enabled: Boolean = true) {
    Button(onClick, enabled = enabled, shape = ControlShape, contentPadding = ActionPadding) {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(7.dp))
        Text(label)
    }
}

@Composable
fun FeaturePanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier.fillMaxWidth().clip(CardShape)
            .background(Brush.linearGradient(listOf(Color(0xFF1C3228), Color(0xFF14211C))))
            .border(1.dp, Color(0xFF395A48), CardShape),
    ) {
        Canvas(Modifier.matchParentSize()) {
            val step = 12.dp.toPx()
            for (column in 1..11) {
                val x = size.width - column * step
                if (x < size.width * .56f) break
                for (row in 1..(size.height / step).toInt()) {
                    drawCircle(ShellColors.Accent.copy(alpha = .19f - column * .012f), 1.dp.toPx(), Offset(x, row * step))
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(18.dp), content = content)
    }
}

@Composable
fun EmptyPanel(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    action: @Composable ColumnScope.() -> Unit = {},
) {
    FeaturePanel(modifier) {
        IconTile(icon, ShellColors.Accent, 46.dp)
        Spacer(Modifier.height(13.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(5.dp))
        Text(description, Modifier.widthIn(max = 340.dp), color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
        action()
    }
}

