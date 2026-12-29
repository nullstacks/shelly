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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AppAccent(val color: Color, val light: Color, val container: Color) {
    Blue(Color(0xFF0A84FF), Color(0xFF0062D6), Color(0xFF082C54)),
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

/** [dim] softens the dark palette with cool charcoal surfaces instead of pure black. */
class ShellPalette(val dark: Boolean, accent: AppAccent, dynamic: ColorScheme? = null, val dim: Boolean = false) {
    // Neutral, low-chroma surfaces: each elevation step is a small, even lift so cards read
    // as layers without heavy outlines.
    val Ink = if (dim) Color(0xFF111318) else if (dark) Color(0xFF000000) else Color(0xFFF2F2F7)
    val Surface = if (dim) Color(0xFF1F232B) else if (dark) Color(0xFF1C1C1E) else Color.White
    val Raised = if (dim) Color(0xFF2B303A) else if (dark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    val Outline = if (dim) Color(0xFF3A404C) else if (dark) Color(0xFF38383A) else Color(0xFFD1D1D6)
    val FieldOutline = if (dark) Color(0xFF6E7689) else Color(0xFF7A8093)
    val Accent = dynamic?.primary ?: if (dark) accent.color else accent.light
    val AccentSurface = if (dark && dynamic == null) accent.container
        else androidx.compose.ui.graphics.lerp(Surface, Accent, if (dark) .17f else .11f)
    /** The accent on cards that stay dark in both themes. */
    val NoticeAccent = dynamic?.let { if (dark) it.primary else it.inversePrimary } ?: accent.color
    val Lilac = if (dark) AppAccent.Violet.color else AppAccent.Violet.light
    val Sky = if (dark) AppAccent.Sky.color else AppAccent.Sky.light
    val Amber = if (dark) Color(0xFFFFCA83) else Color(0xFF874F02)
    val Online = if (dark) Color(0xFF30D158) else Color(0xFF1B7734)
    val Offline = if (dark) Color(0xFFA5AFC5) else Color(0xFF555E75)
    val Danger = if (dark) Color(0xFFFF453A) else Color(0xFFD70015)
    /** Chart colors stay the same under every accent so each resource keeps its own. */
    val ChartCpu = if (dark) Color(0xFF6BA5FF) else Color(0xFF1F63D0)
    val ChartMemory = if (dark) Color(0xFFB79CFA) else Color(0xFF6D45C9)
    val ChartDisk = if (dark) Color(0xFFE5AA55) else Color(0xFF9A5B00)
    val TextHi = if (dim) Color(0xFFF2F3F7) else if (dark) Color(0xFFFFFFFF) else Color(0xFF000000)
    val TextLo = if (dim) Color(0xFFAEB1BA) else if (dark) Color(0xFFAEAEB2) else Color(0xFF636366)
}

private val LocalPalette = staticCompositionLocalOf { ShellPalette(true, AppAccent.Sky) }
val ShellColors: ShellPalette @Composable get() = LocalPalette.current

/** Horizontal inset for the app's content. */
val PageGutter = 16.dp
val DetailTopInset = 16.dp
/** Card edge to its content. End with 4.dp instead when a 48.dp icon button comes last, so its glyph lines up too. */
val CardInset = 16.dp
/** Icon to text, and between form fields, prompt buttons and panels. */
val ItemGap = 12.dp
/** Between cards in a list and between chips. */
val ListGap = 8.dp
/** Leading artwork in grouped rows and in standalone cards. */
val RowIcon = 36.dp
val CardIcon = 40.dp
/** Lists and forms stop growing here so they stay readable on tablets. */
val ContentMaxWidth = 680.dp
val CardShape = RoundedCornerShape(18.dp)
val ControlShape = RoundedCornerShape(13.dp)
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

private val displayFace = FontFamily.SansSerif

private val type = Typography(
    headlineLarge = TextStyle(fontFamily = displayFace, fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.85).sp),
    headlineMedium = TextStyle(fontFamily = displayFace, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp),
    headlineSmall = TextStyle(fontFamily = displayFace, fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.2).sp),
    titleLarge = TextStyle(fontFamily = displayFace, fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.1).sp),
    titleMedium = TextStyle(fontFamily = displayFace, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    titleSmall = TextStyle(fontFamily = displayFace, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = .05.sp),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, letterSpacing = (-.25).sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp),
    labelLarge = TextStyle(fontFamily = displayFace, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = .3.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
)


@Composable
fun ShellyTheme(
    accentName: String = "Sky",
    appearance: String = "System",
    reduceTransparency: Boolean = false,
    haptics: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (appearance) {
        "System" -> isSystemInDarkTheme()
        "Light" -> false
        else -> true
    }
    val dim = appearance == "Dim" || (appearance == "System" && dark)
    val accent = AppAccent.from(accentName)
    val dynamic = if (accent == AppAccent.Wallpaper) wallpaperScheme(dark) else null
    val palette = remember(dark, dim, accent, dynamic) { ShellPalette(dark, accent, dynamic, dim) }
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
            com.shelly.app.ui.design.LocalTactile provides haptics,
            com.shelly.app.ui.components.LocalSolidControls provides reduceTransparency,
            LocalContentColor provides palette.TextHi,
            LocalTextSelectionColors provides TextSelectionColors(palette.Accent, palette.Accent.copy(alpha = .28f)),
            content = {
                com.shelly.app.ui.design.ActionSheetHost {
                    com.shelly.app.ui.design.BannerHost(content)
                }
            },
        )
    }
}
