package com.shelly.app.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import com.shelly.app.R
import com.shelly.app.data.IconStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AppAccent(val color: Color, val light: Color, val container: Color) {
    Violet(Color(0xFFC4ADFF), Color(0xFF6240BB), Color(0xFF403260)),
    Sky(Color(0xFF92D4FF), Color(0xFF006398), Color(0xFF203B50)),
    Mint(Color(0xFF79E3C6), Color(0xFF006955), Color(0xFF173F39)),
    Peach(Color(0xFFFFB796), Color(0xFF92411D), Color(0xFF4D3026)),
    Rose(Color(0xFFFFADCF), Color(0xFF9A275E), Color(0xFF50273D)),
    Wallpaper(Violet.color, Violet.light, Violet.container);

    companion object {
        fun from(name: String) = entries.firstOrNull { it.name == name } ?: Violet
    }
}

@Composable
fun wallpaperScheme(dark: Boolean): ColorScheme? {
    if (android.os.Build.VERSION.SDK_INT < 31) return null
    val context = LocalContext.current
    return if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
}

class ShellPalette(val dark: Boolean, accent: AppAccent, dynamic: ColorScheme? = null) {
    // Neutral, low-chroma surfaces: each elevation step is a small, even lift so cards read
    // as layers without heavy outlines.
    val Ink = if (dark) Color(0xFF101016) else Color(0xFFF6F5FB)
    val Surface = if (dark) Color(0xFF1D1D28) else Color.White
    val Raised = if (dark) Color(0xFF292936) else Color(0xFFEFEDF7)
    val Outline = if (dark) Color(0xFF353543) else Color(0xFFE5E1F0)
    val FieldOutline = if (dark) Color(0xFF6E7689) else Color(0xFF7A8093)
    val Accent = dynamic?.primary ?: if (dark) accent.color else accent.light
    val AccentSurface = if (dark && dynamic == null) accent.container
        else androidx.compose.ui.graphics.lerp(Surface, Accent, if (dark) .17f else .11f)
    val Lilac = if (dark) AppAccent.Violet.color else AppAccent.Violet.light
    val Sky = if (dark) AppAccent.Sky.color else AppAccent.Sky.light
    val Amber = if (dark) Color(0xFFFFCA83) else Color(0xFF874F02)
    val Online = if (dark) AppAccent.Mint.color else AppAccent.Mint.light
    val Offline = if (dark) Color(0xFFA5AFC5) else Color(0xFF555E75)
    val Danger = if (dark) Color(0xFFFFA59F) else Color(0xFFA82A30)
    val TextHi = if (dark) Color(0xFFF2F3F7) else Color(0xFF14161E)
    val TextLo = if (dark) Color(0xFFA7ADBD) else Color(0xFF5A6072)
}

private val LocalPalette = staticCompositionLocalOf { ShellPalette(true, AppAccent.Violet) }
val ShellColors: ShellPalette @Composable get() = LocalPalette.current

/** Horizontal inset for the app's content. */
val PageGutter = 16.dp
val DetailTopInset = 16.dp
/** Lists and forms stop growing here so they stay readable on tablets. */
val ContentMaxWidth = 680.dp
val CardShape = RoundedCornerShape(20.dp)
val ControlShape = RoundedCornerShape(15.dp)
val ActionPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
val Mono = FontFamily.Monospace

private fun ShellPalette.scheme(dynamic: ColorScheme?): ColorScheme {
    val base = dynamic ?: if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Accent, onPrimary = if (dark) Ink else Surface,
        primaryContainer = AccentSurface, onPrimaryContainer = Accent,
        secondary = Amber, onSecondary = if (dark) Ink else Surface,
        secondaryContainer = AccentSurface, onSecondaryContainer = Accent,
        background = Ink, onBackground = TextHi,
        surface = Surface, onSurface = TextHi, surfaceTint = Accent,
        surfaceVariant = Raised, onSurfaceVariant = TextLo,
        outline = FieldOutline, outlineVariant = Outline,
        error = Danger, onError = if (dark) Ink else Surface,
        inverseSurface = TextHi, inverseOnSurface = Ink, inversePrimary = AccentSurface,
        surfaceContainerLowest = Ink, surfaceContainerLow = Ink,
        surfaceContainer = Surface, surfaceContainerHigh = Raised,
        surfaceContainerHighest = Raised,
    )
}

private val displayFace = FontFamily(Font(R.font.space_grotesk, FontWeight.SemiBold))

private val type = Typography(
    headlineLarge = TextStyle(fontFamily = displayFace, fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp),
    headlineMedium = TextStyle(fontFamily = displayFace, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp),
    headlineSmall = TextStyle(fontFamily = displayFace, fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.2).sp),
    titleLarge = TextStyle(fontFamily = displayFace, fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.1).sp),
    titleMedium = TextStyle(fontFamily = displayFace, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    titleSmall = TextStyle(fontFamily = displayFace, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = .05.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = .15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = .1.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = .1.sp),
    labelLarge = TextStyle(fontFamily = displayFace, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = .1.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = .3.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = .1.sp),
)

internal val LocalIconStyle = androidx.compose.runtime.compositionLocalOf { IconStyle.Pixel }

@Composable
fun ShellyTheme(
    accentName: String = "Violet",
    appearance: String = "Dark",
    iconStyle: IconStyle = IconStyle.Pixel,
    content: @Composable () -> Unit,
) {
    val dark = when (appearance) {
        "System" -> isSystemInDarkTheme()
        "Light" -> false
        else -> true
    }
    val accent = AppAccent.from(accentName)
    val dynamic = if (accent == AppAccent.Wallpaper) wallpaperScheme(dark) else null
    val palette = remember(dark, accent, dynamic) { ShellPalette(dark, accent, dynamic) }
    MaterialTheme(
        colorScheme = palette.scheme(dynamic),
        typography = type,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp), small = ControlShape, medium = ControlShape,
            large = CardShape, extraLarge = RoundedCornerShape(26.dp),
        ),
    ) {
        CompositionLocalProvider(
            LocalPalette provides palette,
            LocalIconStyle provides iconStyle,
            LocalContentColor provides palette.TextHi,
            LocalTextSelectionColors provides TextSelectionColors(palette.Accent, palette.Accent.copy(alpha = .28f)),
            content = content,
        )
    }
}
