package com.shelly.app.ui.design

import androidx.compose.animation.core.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset

internal object ShellyMotion {
    fun push(durationMs: Int) = tween<IntOffset>(durationMs, easing = CubicBezierEasing(.3f, .08f, .25f, 1f))
    val alert = tween<Float>(200, easing = LinearOutSlowInEasing)
    val press = spring<Float>(.76f, 620f)
    val thumb = spring<Dp>(.8f, 600f)
    val selection = spring<Dp>(.86f, 580f)
}
