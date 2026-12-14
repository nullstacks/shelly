package com.shelly.app.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AppAccent(val color: Color, val container: Color) {
    Violet(Color(0xFFB9A8FF), Color(0xFF332C53)),
    Sky(Color(0xFF92D4FF), Color(0xFF203B50)),
    Mint(Color(0xFF79E3C6), Color(0xFF173F39)),
    Peach(Color(0xFFFFB796), Color(0xFF4D3026)),
    Rose(Color(0xFFFFADCF), Color(0xFF50273D));

    companion object {
        fun from(name: String) = entries.firstOrNull { it.name == name } ?: Violet
    }
}

object ShellColors {
    val Ink = Color(0xFF0B0E15)
    val Surface = Color(0xFF171C27)
    val Raised = Color(0xFF242C3B)
    val Outline = Color(0xFF364052)
    val FieldOutline = Color(0xFF68768B)
    val Accent: Color @Composable get() = MaterialTheme.colorScheme.primary
    val AccentSurface: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer
    val Lilac = Color(0xFFC3B4FF)
    val Sky = Color(0xFF93CBFF)
    val Amber = Color(0xFFFFCD87)
    val Online = Color(0xFF73E1BD)
    val Offline = Color(0xFF91A0B8)
    val Danger = Color(0xFFFFACA9)
    val TextHi = Color(0xFFF7F6FC)
    val TextLo = Color(0xFFACB8CD)
}

/** Horizontal inset for the app's content. */
val PageGutter = 20.dp
val DetailTopInset = 16.dp
/** Lists and forms stop growing here so they stay readable on tablets. */
val ContentMaxWidth = 680.dp
val CardShape = RoundedCornerShape(18.dp)
val ControlShape = RoundedCornerShape(14.dp)
val ActionPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
val Mono = FontFamily.Monospace

private fun scheme(accent: AppAccent) = darkColorScheme(
    primary = accent.color, onPrimary = ShellColors.Ink,
    primaryContainer = accent.container, onPrimaryContainer = accent.color,
    secondary = ShellColors.Amber, onSecondary = ShellColors.Ink,
    secondaryContainer = accent.container, onSecondaryContainer = accent.color,
    background = ShellColors.Ink, onBackground = ShellColors.TextHi,
    surface = ShellColors.Surface, onSurface = ShellColors.TextHi,
    surfaceVariant = ShellColors.Raised, onSurfaceVariant = ShellColors.TextLo,
    outline = ShellColors.FieldOutline, outlineVariant = ShellColors.Outline,
    error = ShellColors.Danger, onError = ShellColors.Ink,
    inverseSurface = ShellColors.TextHi, inverseOnSurface = ShellColors.Ink, inversePrimary = accent.container,
    surfaceContainerLowest = ShellColors.Ink, surfaceContainerLow = ShellColors.Ink,
    surfaceContainer = ShellColors.Surface, surfaceContainerHigh = ShellColors.Raised,
    surfaceContainerHighest = ShellColors.Raised,
)

private val type = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.7).sp),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.2).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .1.sp),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = .1.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = .2.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = .15.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = .12.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = .1.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = .4.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = .5.sp),
)

private fun selection(accent: AppAccent) = TextSelectionColors(
    handleColor = accent.color,
    backgroundColor = accent.color.copy(alpha = .3f),
)

@Composable
fun ShellyTheme(accentName: String = "Violet", content: @Composable () -> Unit) {
    val accent = AppAccent.from(accentName)
    MaterialTheme(
        colorScheme = scheme(accent),
        typography = type,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp), small = ControlShape, medium = ControlShape,
            large = CardShape, extraLarge = RoundedCornerShape(24.dp),
        ),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides ShellColors.TextHi,
            LocalTextSelectionColors provides selection(accent),
            content = content,
        )
    }
}
