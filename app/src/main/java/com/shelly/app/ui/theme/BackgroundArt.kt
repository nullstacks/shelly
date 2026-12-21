package com.shelly.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import com.shelly.app.data.AppBackground
import kotlin.math.*

/**
 * Static art shared by the workspace and picker. Keep the expensive geometry on its own
 * layer. Moving the intensity slider only changes the tint above it.
 */
@Composable
internal fun BackgroundArt(
    style: AppBackground,
    intensity: Int,
    modifier: Modifier = Modifier,
    swatch: Boolean = false,
) {
    val palette = ShellColors
    if (style == AppBackground.Default) {
        Spacer(modifier.background(palette.Ink))
        return
    }
    val dark = palette.dark
    var dimensions by remember { mutableStateOf(IntSize.Zero) }
    val key = ArtKey(style, dark, swatch, dimensions)
    val artwork by produceState<Artwork?>(null, key) {
        value = artworkCache.get(key)
        // Measurement can change before this effect starts. Validate the exact size used
        // by the worker so a first-frame zero radius never reaches a radial gradient.
        if (value == null && key.dimensions.width > 0 && key.dimensions.height > 0) {
            value = withContext(Dispatchers.Default) {
                val size = key.dimensions.toSize()
                when (style) {
                    AppBackground.AmbientMesh -> mesh(size, dark)
                    AppBackground.AuroraGlow -> aurora(size, dark)
                    AppBackground.DottedGrid -> dots(size, dark, swatch)
                    AppBackground.TopographicLines -> contours(size, dark, swatch)
                    else -> circuit(size, dark, swatch)
                }.also { artworkCache.put(key, it) }
            }
        }
    }
    val art = Modifier.fillMaxSize().onSizeChanged { dimensions = it }.background(palette.Ink)
        .drawWithCache {
            val render = artwork
            onDrawBehind { render?.invoke(this) }
        }
    // Keep headings and system icons readable over the brightest part of each gradient.
    val limit = when {
        swatch -> 1f
        style == AppBackground.AmbientMesh || style == AppBackground.AuroraGlow -> if (dark) .56f else .65f
        else -> 1f
    }
    Box(modifier) {
        Spacer(art)
        val opacity = if (swatch) 1f else limit * intensity.coerceIn(10, 100) / 100f
        if (opacity < 1f) Spacer(Modifier.fillMaxSize().background(palette.Ink.copy(alpha = 1f - opacity)))
    }
}

private typealias Artwork = DrawScope.() -> Unit
private data class ArtKey(val style: AppBackground, val dark: Boolean, val swatch: Boolean, val dimensions: IntSize)
private val artworkCache = android.util.LruCache<ArtKey, Artwork>(10)

// Elliptical pools of color overlap across the central diagonal, fading to deep blue at the edges.
private fun mesh(size: Size, dark: Boolean): Artwork {
    val base = Brush.verticalGradient(
        if (dark) listOf(Color(0xFF071C4D), Color(0xFF182B83), Color(0xFF010731))
        else listOf(Color(0xFFE4EDFF), Color(0xFFD3D5FF), Color(0xFFF3F6FF))
    )
    data class Pool(val center: Offset, val brush: Brush, val aspect: Float)
    fun pool(x: Float, y: Float, rx: Float, ry: Float, night: Long, day: Long): Pool {
        val c = Color(if (dark) night else day)
        val center = Offset(x * size.width, y * size.height)
        val radius = rx * size.width
        val fade = Brush.radialGradient(
            0f to c, .34f to c.copy(alpha = .78f), .7f to c.copy(alpha = .27f),
            1f to c.copy(alpha = 0f), center = center, radius = radius,
        )
        return Pool(center, fade, ry * size.height / radius)
    }
    val pools = listOf(
        pool(-.14f, .27f, .88f, .38f, 0xFF2468FF, 0xFF8DB7FF),
        pool(.08f, .39f, .95f, .36f, 0xFFA857FC, 0xFFBD93EF),
        pool(.98f, .56f, .82f, .29f, 0xFF885CEA, 0xFFBA9AEA),
        pool(.83f, .50f, .66f, .22f, 0xFFDD586F, 0xFFFFAEAB),
        pool(.25f, .412f, .68f, .226f, 0xFFEC6DCC, 0xFFFFADDE),
        pool(.5f, .51f, .69f, .22f, 0xFF7285DE, 0xFFA5B6E8),
        pool(.48f, .446f, .60f, .162f, 0xFFEF9089, 0xFFFFD6AF),
    )
    return {
        drawRect(base)
        for (p in pools) scale(1f, p.aspect, p.center) {
            drawCircle(p.brush, radius = size.width, center = p.center)
        }
    }
}

// A broad dark oval leaves two curved bands of coral and violet at the ends of the screen.
private fun aurora(size: Size, dark: Boolean): Artwork {
    val colors = if (dark) listOf(0xFF101942, 0xFF1A2055, 0xFF573891, 0xFFBA5799, 0xFFFF7087, 0xFFFFAC77)
        else listOf(0xFFF5F6FF, 0xFFECEBFF, 0xFFC8BAF5, 0xFFDAA1E5, 0xFFFFA5AA, 0xFFFFD5A4)
    val stops = listOf(0f, .50f, .68f, .80f, .865f, .94f)
    val radius = size.width * 1.26f
    val gradient = Brush.radialGradient(
        *stops.mapIndexed { i, stop -> stop to Color(colors[i]) }.toTypedArray(),
        center = size.center, radius = radius,
    )
    val sy = .548f * size.height / radius
    return {
        scale(1f, sy, size.center) {
            drawRect(gradient, Offset(0f, size.center.y - radius), Size(size.width, 2 * radius))
        }
    }
}

private fun dots(size: Size, dark: Boolean, swatch: Boolean): Artwork {
    val spacing = max(size.minDimension, size.maxDimension / 2.5f) / (if (swatch) 15f else 46f)
    val columns = ceil(size.width / spacing).toInt()
    val rows = ceil(size.height / spacing).toInt()
    val points = buildList<Offset> {
        for (j in 0 until rows) for (i in 0 until columns) {
            add(Offset((i + .5f) * spacing, (j + .5f) * spacing))
        }
    }
    val tint = if (dark) Color(0xFFBDC9EB) else Color(0xFF505E86)
    return {
        drawRect(if (dark) Color(0xFF161924) else Color(0xFFF3F5FB))
        drawPoints(points, PointMode.Points, tint.copy(alpha = if (swatch) .31f else .17f),
            strokeWidth = spacing * .18f, cap = StrokeCap.Round)
    }
}

// Sample a warped height field. Interpolate contour crossings inside each triangle to
// keep the lines continuous through saddles, bends and isolated closed summits.
private fun contours(size: Size, dark: Boolean, swatch: Boolean): Artwork {
    val unit = max(size.minDimension, size.maxDimension / 2.5f)
    val step = unit / if (swatch) 46 else 96
    val cols = ceil(size.width / step).toInt() + 1
    val rows = ceil(size.height / step).toInt() + 1
    val frequency = (if (swatch) 2.5 else 5.2) * step / unit
    fun height(i: Int, j: Int): Float {
        val x = i * frequency
        val y = j * frequency
        val u = x + .33 * sin(1.66 * y + x) + .08 * cos(3.85 * y - 2.4 * x)
        val v = y + .32 * cos(1.83 * x - .6 * y) + .06 * sin(3.2 * x + 3.7 * y)
        return (sin(u + .29 * v) * 1.6 + cos(1.52 * v + .43 * u) +
            .66 * sin(1.9 * u - 1.32 * v) + .21 * cos(3.1 * u + 1.74 * v)).toFloat()
    }
    val heights = FloatArray(cols * rows) { height(it % cols, it / cols) }
    val path = Path()
    fun segment(a: Int, b: Int, c: Int) {
        val lo = minOf(heights[a], heights[b], heights[c])
        val hi = maxOf(heights[a], heights[b], heights[c])
        val interval = if (swatch) .38f else .235f
        var level = ceil(lo / interval) * interval
        while (level < hi) {
            var first = true
            fun edge(p: Int, q: Int) {
                if ((heights[p] > level) == (heights[q] > level)) return
                val f = (level - heights[p]) / (heights[q] - heights[p])
                val x = (p % cols + f * (q % cols - p % cols)) * step
                val y = (p / cols + f * (q / cols - p / cols)) * step
                if (first) path.moveTo(x, y) else path.lineTo(x, y)
                first = false
            }
            edge(a, b)
            edge(b, c)
            edge(c, a)
            level += interval
        }
    }
    for (j in 0 until rows - 1) for (i in 0 until cols - 1) {
        val k = j * cols + i
        segment(k, k + 1, k + cols)
        segment(k + 1, k + cols + 1, k + cols)
    }
    val stroke = Stroke(width = unit / if (swatch) 150 else 460, cap = StrokeCap.Round)
    val tint = if (dark) Color(0xFFD3DBF4) else Color(0xFF42527C)
    return {
        drawRect(if (dark) Color(0xFF090A10) else Color(0xFFF4F5FA))
        drawPath(path, tint.copy(alpha = if (swatch) .25f else .155f), style = stroke)
    }
}

// Parallel traces with 45-degree elbows and hollow plated contacts, in board coordinates.
private fun circuit(size: Size, dark: Boolean, swatch: Boolean): Artwork {
    val unit = max(size.minDimension, size.maxDimension / 2.25f) / if (swatch) 220f else 400f
    val width = size.width / unit
    val height = size.height / unit
    val traces = Path()
    val contacts = Path()
    val radius = 2.05f
    fun pad(x: Float, y: Float) = contacts.addOval(androidx.compose.ui.geometry.Rect(Offset(x, y), radius))
    fun track(x: Float, y: Float, vararg steps: Float) {
        pad(x, y)
        val len = hypot(steps[0], steps[1])
        traces.moveTo(x + radius * steps[0] / len, y + radius * steps[1] / len)
        var px = x
        var py = y
        for (i in steps.indices step 2) {
            px += steps[i]
            py += steps[i + 1]
            traces.lineTo(px, py)
        }
    }
    // Stagger the sockets so buses interlock. Repeat off the edges in wide windows.
    for (board in 0..(width / 400).toInt()) {
        val x = board * 400f + if (swatch) -57f else 0f
        val y = height * .53f
        for (i in 0..3) {
            val d = i * 7f
            track(x + 66 + d, y - 39, 0f, -73f + d * .44f, 51f, -51f, 0f, -200f)
            track(x + 111, y - 8 + d, -72f + d, 0f, -86f, 86f)
            track(x + 145 + d, y - 5, 0f, 60f + d, -38f, 38f, 0f, 280f)
            track(x + 66 + d, y + 43, 0f, 73f - d, 23f, 23f, 0f, 240f)
            track(x + 174 + d, y + 41 + d * .45f, 42f, -42f, 0f, -78f - d * .55f, -30f, -30f, 0f, -250f)
            track(x + 177, y + 79 + d, 25f, 25f, 65f + d, 0f, 22f, -22f, 117f, 0f)
            track(x + 248, y + 28 + d, 68f + d, 0f, 75f, -75f)
            track(x + 123 + d, y - 47, 40f, -40f, 0f, -170f)
            track(x + 25 + d * .6f, y - 71 + d, -78f, 78f)
        }
        for (i in 0..2) {
            val d = i * 8f
            track(x + 272 + d, y - 22 + d, 24f, -24f, 0f, -47f - d, -21f, -21f, 0f, -200f)
            track(x + 320 + d, y - 55, 33f, -33f, 0f, -190f)
            track(x + 50 - d, y + 42 + d, -28f, 28f, 0f, 230f)
            track(x + 192, y + 147 + d, 96f + d, 0f, 26f, -26f, 92f, 0f)
        }
        track(x + 71, y - 24, 40f, 0f, 19f, 19f, 0f, 16f)
        pad(x + 130, y + 13)
        track(x + 164, y - 21, 0f, -18f, 29f, -29f, 0f, -20f)
        pad(x + 193, y - 90)
        track(x + 49, y - 65, 0f, -51f)
        pad(x + 49, y - 118)
        track(x + 118, y - 100, 0f, 20f, 9f, 0f, 19f, -19f, 0f, -43f)
        track(x + 194, y - 42, 0f, 33f, -14f, 14f)
        pad(x + 179, y + 6)
        track(x + 298, y - 64, 0f, -61f, 24f, -24f, 0f, -112f)
        track(x + 367, y - 13, 47f, -47f)
        track(x + 110, y + 33, 0f, 30f, -12f, 12f)
        pad(x + 97, y + 76)
        track(x + 245, y - 15, 0f, -21f, 14f, -14f, 0f, -42f)
        track(x + 209, y + 89, 55f, 0f)
        pad(x + 266, y + 89)
        track(x + 133, y + 111, 0f,41f, 24f,24f, 0f,190f)
    }
    val color = if (dark) Color(0xFFB9C6E7) else Color(0xFF354B7B)
    fun fade(alpha: Float) = Brush.radialGradient(
        0f to color.copy(alpha = alpha), .5f to color.copy(alpha = alpha * .58f),
        1f to color.copy(alpha = alpha * .045f),
        center = Offset(width * .33f, height * .51f), radius = max(355f, width * .77f),
    )
    val tracks = fade(if (swatch) .39f else .255f)
    val pads = fade(if (swatch) .64f else .46f)
    val line = Stroke(if (swatch) 1.45f else 1f, join = StrokeJoin.Round)
    val ring = Stroke(1.4f)
    return {
        drawRect(if (dark) Color(0xFF151824) else Color(0xFFF1F4FB))
        scale(unit, unit, Offset.Zero) {
            drawPath(traces, tracks, style = line)
            drawPath(contacts, pads, style = ring)
        }
    }
}
