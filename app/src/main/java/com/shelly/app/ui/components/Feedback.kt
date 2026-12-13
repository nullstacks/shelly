package com.shelly.app.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/** Keep the hit target fixed while the button itself responds to a press. */
@Composable
fun Modifier.pressFeedback(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) .97f else 1f, tween(130, easing = CubicBezierEasing(.23f, 1f, .32f, 1f)),
        label = "Button press",
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}
