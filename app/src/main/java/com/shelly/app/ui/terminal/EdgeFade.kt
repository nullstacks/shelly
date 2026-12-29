package com.shelly.app.ui.terminal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.design.ShellyMotion

private val FadeWidth = 28.dp

/** Items melt away as they slide behind the fixed buttons. An end with nothing more to scroll stays clear. */
@Composable
internal fun Modifier.edgeFade(state: ScrollableState): Modifier {
    val before by animateFloatAsState(if (state.canScrollBackward) 1f else 0f, ShellyMotion.alert, label = "Fade before")
    val after by animateFloatAsState(if (state.canScrollForward) 1f else 0f, ShellyMotion.alert, label = "Fade after")
    // The fade erases only this row, so the glass behind it stays intact.
    return graphicsLayer {
        compositingStrategy = if (before > 0f || after > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }.drawWithContent {
        drawContent()
        val width = FadeWidth.toPx().coerceAtMost(size.width / 3)
        val rtl = layoutDirection == LayoutDirection.Rtl
        fun fade(amount: Float, left: Boolean) {
            if (amount <= 0f) return
            val edge = Color.Black.copy(alpha = 1f - amount)
            val x = if (left) 0f else size.width - width
            drawRect(
                Brush.horizontalGradient(if (left) listOf(edge, Color.Black) else listOf(Color.Black, edge), x, x + width),
                Offset(x, 0f), Size(width, size.height), blendMode = BlendMode.DstIn,
            )
        }
        fade(before, left = !rtl)
        fade(after, left = rtl)
    }
}
