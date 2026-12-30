package com.shelly.app.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.theme.ShellColors

internal val LocalSolidControls = staticCompositionLocalOf { false }

/** True inside a floating bar or a panel, where buttons are plain. Only a page's own buttons float. */
internal val LocalOnGlass = compositionLocalOf { false }

/** Light catches the top edge of everything that floats, and of the highlight that slides in it. */
@Composable
internal fun glassEdge(): Brush {
    val palette = ShellColors
    return remember(palette) { Brush.verticalGradient(listOf(Color.White.copy(alpha = if (palette.dark) .24f else .96f), palette.Outline.copy(alpha = .65f))) }
}

/** A control that floats over the page and lets a little of it through. More than this lets text beneath show between the labels. */
@Composable
internal fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(34.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = ShellColors
    val solid = LocalSolidControls.current || Build.VERSION.SDK_INT < 31
    val tint = palette.Surface.copy(alpha = if (solid) 1f else if (palette.dark) .9f else .94f)
    Surface(
        modifier = modifier,
        shape = shape,
        color = Color.Transparent,
        shadowElevation = 7.dp,
        border = BorderStroke(.75.dp, glassEdge()),
    ) {
        Box {
            CompositionLocalProvider(LocalOnGlass provides true) {
                Box(Modifier.background(tint).background(Brush.verticalGradient(listOf(
                    Color.White.copy(alpha = if (palette.dark) .06f else .16f), Color.Transparent,
                ))), content = content)
            }
        }
    }
}
