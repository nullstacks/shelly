package com.shelly.app.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object ShellColors {
    val Ink = Color(0xFF0D1211)
    val Surface = Color(0xFF151D1A)
    val Raised = Color(0xFF202B26)
    val Outline = Color(0xFF34443C)
    val Accent = Color(0xFFAAF6CC)
    val AccentSurface = Color(0xFF203A2D)
    val Amber = Color(0xFFEBC487)
    val Online = Color(0xFF82DCAD)
    val Offline = Color(0xFF73887D)
    val Danger = Color(0xFFFFA8A4)
    val TextHi = Color(0xFFF0F6F2)
    val TextLo = Color(0xFFA8BAB0)
}

val PageGutter = 22.dp
val CardShape = RoundedCornerShape(18.dp)
val ControlShape = RoundedCornerShape(12.dp)
val ActionPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
val Mono = FontFamily.Monospace

private val scheme = darkColorScheme(
    primary = ShellColors.Accent, onPrimary = ShellColors.Ink,
    primaryContainer = ShellColors.AccentSurface, onPrimaryContainer = ShellColors.Accent,
    secondary = ShellColors.Amber, onSecondary = ShellColors.Ink,
    secondaryContainer = ShellColors.AccentSurface, onSecondaryContainer = ShellColors.Accent,
    background = ShellColors.Ink, onBackground = ShellColors.TextHi,
    surface = ShellColors.Surface, onSurface = ShellColors.TextHi,
    surfaceVariant = ShellColors.Raised, onSurfaceVariant = ShellColors.TextLo,
    outline = ShellColors.Outline, outlineVariant = ShellColors.Outline,
    error = ShellColors.Danger, onError = ShellColors.Ink,
    surfaceContainer = ShellColors.Surface, surfaceContainerHigh = ShellColors.Raised,
)

private val type = Typography(
    headlineLarge = TextStyle(fontSize = 38.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.3).sp),
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.5).sp),
    titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun ShellyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = scheme,
        typography = type,
        shapes = Shapes(small = ControlShape, medium = ControlShape, large = CardShape, extraLarge = RoundedCornerShape(24.dp)),
    ) {
        CompositionLocalProvider(LocalContentColor provides ShellColors.TextHi, content = content)
    }
}

