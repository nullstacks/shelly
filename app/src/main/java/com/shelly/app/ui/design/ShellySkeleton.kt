package com.shelly.app.ui.design

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.theme.ShellColors
import kotlinx.coroutines.delay
import kotlin.math.abs

internal enum class SkeletonKind { Rows, Files, Agents, History, Health, Reply, Devices, Scan }

/** Delay only the placeholder. Removing the loading branch cancels the timer and the drawing clock. */
@Composable
internal fun ShellyAfterDelay(content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(180); visible = true }
    if (visible) content()
}

@Composable
internal fun ShellySkeleton(label: String, kind: SkeletonKind, modifier: Modifier = Modifier) {
    ShellyAfterDelay {
        val ink = ShellColors.TextLo
        val accent = ShellColors.Accent
        val glyph = if (kind == SkeletonKind.Files) remember(accent) {
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = accent.toArgb()
                textAlign = android.graphics.Paint.Align.CENTER
                typeface = android.graphics.Typeface.MONOSPACE
            }
        } else null
        val phase = rememberInfiniteTransition(label = "Loading").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "Shimmer",
        )
        val height = when (kind) {
            SkeletonKind.Health -> 272
            SkeletonKind.Reply -> 78
            SkeletonKind.Agents -> 184
            SkeletonKind.Scan -> 3
            else -> 168
        }
        // One draw pass and one accessibility node for the entire placeholder.
        Canvas(modifier.fillMaxWidth().height(height.dp).semantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        }) {
            val p = phase.value
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            fun bar(x: Float, y: Float, width: Float, height: Float, offset: Float = 0f) {
                val wave = (1f - abs(p * 2.6f - .8f - y / h - offset) * 1.6f).coerceAtLeast(0f)
                drawRoundRect(ink.copy(alpha = .11f + .12f * wave), Offset(x, y),
                    Size(width, height), CornerRadius(minOf(height / 2, 8.dp.toPx())))
            }
            val line = minOf(10.dp.toPx(), h / 8)
            when (kind) {
                SkeletonKind.Scan -> {
                    drawRect(accent, alpha = .12f)
                    drawRect(accent, Offset(w * (p * 1.3f - .3f).coerceAtLeast(0f), 0f),
                        Size(w * minOf(.3f, p * 1.3f, (1 - p) * 1.3f), h))
                }
                SkeletonKind.Reply -> repeat(3) { i ->
                    bar(0f, h * (i + .4f) / 3, w * when (i) { 0 -> .85f; 1 -> .96f; else -> .57f }, line)
                }
                SkeletonKind.Health -> {
                    val span = w * .47f
                    repeat(4) { i ->
                        val x = (i % 2) * w * .53f
                        val y = (i / 2) * h * .34f
                        bar(x, y + h * .04f, span * .72f, line)
                        bar(x, y + h * .12f, span * .48f, line * 2)
                        bar(x, y + h * .23f, span, line)
                    }
                    bar(0f, h * .7f, w, h * .27f)
                }
                else -> {
                    val rows = if (kind == SkeletonKind.Agents) 2 else 3
                    val step = h / rows
                    val icon = minOf(34.dp.toPx(), w * .17f, step * .65f)
                    val start = icon * 1.4f
                    repeat(rows) { i ->
                        val y = step * (i + .5f)
                        val center = Offset(icon / 2, y)
                        when (kind) {
                            SkeletonKind.Devices -> {
                                drawCircle(accent, icon * .11f, center)
                                val radius = (p + i / 3f) % 1f
                                drawCircle(accent, icon * (.15f + .35f * radius), center,
                                    alpha = .6f * (1 - radius), style = Stroke(2.dp.toPx()))
                            }
                            SkeletonKind.History -> {
                                if (i > 0) drawLine(ink, center.copy(y = y - step), center, 2.dp.toPx(), alpha = .2f)
                                drawCircle(accent, icon * .15f, center)
                            }
                            SkeletonKind.Files -> {
                                bar(0f, y - icon * .38f, icon * .48f, icon * .3f)
                                bar(0f, y - icon * .24f, icon, icon * .62f)
                                glyph?.let { paint ->
                                    val fall = (p + .5f + i * .33f) % 1f
                                    paint.textSize = icon * .34f
                                    paint.alpha = (180 * (1 - abs(fall * 2 - 1))).toInt()
                                    val symbol = when (i) { 0 -> ".kt"; 1 -> "/"; else -> ".sh" }
                                    drawContext.canvas.nativeCanvas.drawText(symbol, center.x,
                                        y + icon * (fall - .32f), paint)
                                }
                            }
                            else -> bar(0f, y - icon / 2, icon, icon)
                        }
                        bar(start, y - line * 1.4f, (w - start) * (.68f - i * .11f), line)
                        bar(start, y + line * .4f, (w - start) * (.84f - i * .07f), line * .8f, .1f)
                        if (kind == SkeletonKind.Agents) bar(start, y + line * 2, (w - start) * .43f, line)
                    }
                }
            }
        }
    }
}
