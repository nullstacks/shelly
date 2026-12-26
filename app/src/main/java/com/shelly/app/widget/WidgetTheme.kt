package com.shelly.app.widget

import android.content.Context
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.shelly.app.R
import com.shelly.app.data.AppSettings
import com.shelly.app.ui.theme.AppAccent
import com.shelly.app.ui.theme.CardInset
import com.shelly.app.ui.theme.ShellPalette

/** The app's palette for a widget. "System" carries both appearances, so the launcher can switch by itself. */
internal class WidgetColors(private val day: ShellPalette, private val night: ShellPalette) {
    val surface = pick { it.Surface }
    val raised = pick { it.Raised }
    val text = pick { it.TextHi }
    val soft = pick { it.TextLo }
    val accent = pick { it.Accent }
    val accentSurface = pick { it.AccentSurface }
    val online = pick { it.Online }
    val amber = pick { it.Amber }
    val danger = pick { it.Danger }
    val offline = pick { it.Offline }

    private fun pick(color: (ShellPalette) -> Color): ColorProvider = ColorProvider(color(day), color(night))

    companion object {
        fun from(context: Context, settings: AppSettings): WidgetColors {
            val accent = AppAccent.from(settings.accent)
            fun palette(dark: Boolean, dim: Boolean): ShellPalette {
                val dynamic = if (accent != AppAccent.Wallpaper || Build.VERSION.SDK_INT < 31) null
                    else if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                return ShellPalette(dark, accent, dynamic, dim)
            }
            return when (settings.appearance) {
                "System" -> WidgetColors(palette(false, false), palette(true, true))
                "Light" -> palette(false, false).let { WidgetColors(it, it) }
                else -> palette(true, settings.appearance == "Dim").let { WidgetColors(it, it) }
            }
        }
    }
}

private val LocalWidgetColors = staticCompositionLocalOf {
    WidgetColors(ShellPalette(false, AppAccent.Violet), ShellPalette(true, AppAccent.Violet, dim = true))
}
internal val widgetColors: WidgetColors @Composable get() = LocalWidgetColors.current

internal val WideFrom = 200.dp
internal val TallFrom = 240.dp

/** The card behind every widget. */
@Composable
internal fun WidgetFrame(colors: WidgetColors, open: Action? = null, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalWidgetColors provides colors) {
        var modifier = GlanceModifier.fillMaxSize().appWidgetBackground()
            .background(ImageProvider(R.drawable.widget_card), colorFilter = ColorFilter.tint(colors.surface))
        if (Build.VERSION.SDK_INT >= 31) modifier = modifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)
        if (open != null) modifier = modifier.clickable(open)
        Box(modifier, contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
internal fun WidgetText(
    text: String, modifier: GlanceModifier = GlanceModifier, size: TextUnit = 15.sp, color: ColorProvider = widgetColors.text,
    strong: Boolean = false, center: Boolean = false, lines: Int = 1,
) = Text(text, modifier, TextStyle(color = color, fontSize = size,
    fontWeight = if (strong) FontWeight.Medium else FontWeight.Normal,
    textAlign = if (center) TextAlign.Center else TextAlign.Start), maxLines = lines)

/** A 48dp touch target around a 22dp icon. */
@Composable
internal fun WidgetIconAction(icon: ImageProvider, label: String, action: Action) {
    Box(GlanceModifier.size(48.dp).clickable(action), contentAlignment = Alignment.Center) {
        Image(icon, label, GlanceModifier.size(22.dp), colorFilter = ColorFilter.tint(widgetColors.accent))
    }
}

/** One centered message, with the artwork left out when there is no room for it. */
@Composable
internal fun WidgetMessage(title: String, height: Dp, art: Int? = null, detail: String? = null) {
    val scale = fontScale()
    Column(GlanceModifier.fillMaxSize().padding(CardInset), Alignment.CenterVertically, Alignment.CenterHorizontally) {
        if (art != null && height >= 100.dp + 20.dp * scale) {
            Image(ImageProvider(art), null, GlanceModifier.size(if (height >= TallFrom) 96.dp else 52.dp))
            Spacer(GlanceModifier.height(8.dp))
        }
        WidgetText(title, strong = true, center = true, lines = 2)
        if (detail != null && height >= 150.dp * scale) WidgetText(detail, size = 13.sp, color = widgetColors.soft, center = true, lines = 2)
    }
}

@Composable
internal fun fontScale(): Float = LocalContext.current.resources.configuration.fontScale.coerceAtLeast(1f)
