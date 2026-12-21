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
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.theme.ShellColors

internal val LocalSolidControls = staticCompositionLocalOf { false }

@Composable
internal fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(34.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = ShellColors
    val solid = LocalSolidControls.current || Build.VERSION.SDK_INT < 31
    val tint = palette.Surface.copy(alpha = if (solid) 1f else .94f)
    Surface(
        modifier = modifier,
        shape = shape,
        color = Color.Transparent,
        shadowElevation = 7.dp,
        border = BorderStroke(.75.dp, Brush.verticalGradient(listOf(
            Color.White.copy(alpha = if (palette.dark) .24f else .96f),
            palette.Outline.copy(alpha = .65f),
        ))),
    ) {
        Box {
            Box(Modifier.background(tint).background(Brush.verticalGradient(listOf(
                Color.White.copy(alpha = if (palette.dark) .06f else .16f), Color.Transparent,
            ))), content = content)
        }
    }
}
