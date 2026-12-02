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

object ShellColors {
    val Ink = Color(0xFF131821)
    val Surface = Color(0xFF1C2431)
    val Raised = Color(0xFF283449)
    val Outline = Color(0xFF39475B)
    /** Boundary of interactive inputs. About 3.4:1 on [Surface], so fields stay findable. */
    val FieldOutline = Color(0xFF748299)
    val Accent = Color(0xFF8BD9FF)
    val AccentSurface = Color(0xFF233C54)
    val Lilac = Color(0xFFD4BBFF)
    val Amber = Color(0xFFFFCF8D)
    val Online = Color(0xFF72DAB8)
    val Offline = Color(0xFF8490A4)
    val Danger = Color(0xFFFFB5AF)
    val TextHi = Color(0xFFF2F5FC)
    val TextLo = Color(0xFFB0BED1)
}

/** Horizontal page margin. Matches the 16dp title inset of Material top app bars. */
val PageGutter = 20.dp
/** Lists and forms stop growing here so they stay readable on tablets. */
val ContentMaxWidth = 680.dp
val CardShape = RoundedCornerShape(19.dp)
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
    outline = ShellColors.FieldOutline, outlineVariant = ShellColors.Outline,
    error = ShellColors.Danger, onError = ShellColors.Ink,
    inverseSurface = ShellColors.TextHi, inverseOnSurface = ShellColors.Ink, inversePrimary = ShellColors.AccentSurface,
    surfaceContainerLowest = ShellColors.Ink, surfaceContainerLow = ShellColors.Ink,
    surfaceContainer = ShellColors.Surface, surfaceContainerHigh = ShellColors.Raised,
    surfaceContainerHighest = ShellColors.Raised,
)

private val type = Typography(
    headlineLarge = TextStyle(fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.5).sp),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.3).sp),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.2).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = .1.sp),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = .1.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = .2.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = .15.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = .3.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = .1.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = .4.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = .5.sp),
)

private val selection = TextSelectionColors(
    handleColor = ShellColors.Accent,
    backgroundColor = ShellColors.Accent.copy(alpha = .3f),
)

@Composable
fun ShellyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = scheme,
        typography = type,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp), small = ControlShape, medium = ControlShape,
            large = CardShape, extraLarge = RoundedCornerShape(24.dp),
        ),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides ShellColors.TextHi,
            LocalTextSelectionColors provides selection,
            content = content,
        )
    }
}
