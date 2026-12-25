package com.shelly.app.ui.design

import androidx.compose.animation.core.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset

internal object ShellyMotion {
    val page = tween<IntOffset>(300, easing = CubicBezierEasing(.2f, .1f, .1f, 1f))
    val clear = tween<Float>(110, easing = LinearEasing)
    val reveal = tween<Float>(200, delayMillis = 60, easing = LinearOutSlowInEasing)
    val tabIn = tween<Float>(160, easing = LinearOutSlowInEasing)
    val tabOut = tween<Float>(90, easing = LinearEasing)
    val alert = tween<Float>(200, easing = LinearOutSlowInEasing)
    val panel = tween<Float>(260, easing = CubicBezierEasing(.2f, .1f, .1f, 1f))
    val press = spring<Float>(.76f, 620f)
    val thumb = spring<Dp>(.8f, 600f)
    val selection = spring<Dp>(.86f, 580f)
}
