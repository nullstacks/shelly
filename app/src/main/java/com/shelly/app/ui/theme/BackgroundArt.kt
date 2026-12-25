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
import com.shelly.app.data.BackgroundColor
import com.shelly.app.data.PatternSize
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
    color: BackgroundColor = BackgroundColor.Original,
    size: PatternSize = PatternSize.Medium,
) {
    val palette = ShellColors
    val source = when (color) {
        BackgroundColor.Theme -> palette.Accent
        BackgroundColor.Original -> null
        else -> AppAccent.from(color.name).let { if (palette.dark) it.color else it.light }
    }
    if (style == AppBackground.Default) {
        Spacer(modifier.background(if (source == null) palette.Ink else source.over(palette.Ink, if (palette.dark) .09f else .07f)))
        return
    }
    val dark = palette.dark
    val colors = remember(style, dark, palette.Ink, source) { artColors(style, dark, palette.Ink, source) }
    val zoom = if (style.patterned) size.scale else 1f
    var dimensions by remember { mutableStateOf(IntSize.Zero) }
    val key = ArtKey(style, colors, zoom, swatch, dimensions)
    val artwork by produceState<ImageBitmap?>(null, key) {
        value = artworkCache.get(key)
        // Measurement can change before this effect starts. Validate the exact size used
        // by the worker so a first-frame zero radius never reaches a radial gradient.
        if (value == null && key.dimensions.width > 0 && key.dimensions.height > 0) {
            value = withContext(Dispatchers.Default) {
                val area = key.dimensions.toSize()
                when (style) {
                    AppBackground.AmbientMesh -> mesh(area, colors)
                    AppBackground.AuroraGlow -> aurora(area, colors)
                    AppBackground.DottedGrid -> dots(area, colors, zoom, swatch)
                    AppBackground.TopographicLines -> contours(area, colors, zoom, swatch)
                    else -> circuit(area, colors, zoom, swatch)
                }.render(area, if (style.patterned) 1f else GradientScale).also { artworkCache.put(key, it) }
            }
        }
    }
    val art = Modifier.fillMaxSize().onSizeChanged { dimensions = it }.background(palette.Ink)
        .drawWithCache {
            val render = artwork
            val area = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt())
            onDrawBehind {
                if (render != null) drawImage(render, dstSize = area, filterQuality = FilterQuality.Low)
            }
        }
    // Keep headings and system icons readable over the brightest part of each gradient.
    val limit = when {
        swatch -> 1f
        style == AppBackground.AmbientMesh || style == AppBackground.AuroraGlow -> gradientLimit(dark)
        else -> 1f
    }
    Box(modifier) {
        Spacer(art)
        val opacity = if (swatch) 1f else limit * intensity.coerceIn(10, 100) / 100f
        if (opacity < 1f) Spacer(Modifier.fillMaxSize().background(palette.Ink.copy(alpha = 1f - opacity)))
    }
}

private typealias Artwork = DrawScope.() -> Unit
private data class ArtKey(val style: AppBackground, val colors: ArtColors, val zoom: Float, val swatch: Boolean, val dimensions: IntSize)

// Gradients have no fine detail, so a quarter-size bitmap looks the same and takes a sixteenth of the memory.
private const val GradientScale = .25f

/** Paints once into a bitmap, so page transitions copy pixels instead of tracing thousands of lines per frame. */
private fun Artwork.render(area: Size, scale: Float): ImageBitmap {
    val width = (area.width * scale).roundToInt().coerceAtLeast(1)
    val height = (area.height * scale).roundToInt().coerceAtLeast(1)
    val image = ImageBitmap(width, height)
    val paint = this
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
        androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, Canvas(image), area,
    ) { scale(width / area.width, height / area.height, Offset.Zero) { paint() } }
    image.prepareToDraw()
    return image
}

/** Limited by memory. A full-screen pattern on a large phone takes about 18 MB. */
internal const val ArtworkCacheBytes = 48 * 1024 * 1024
private val artworkCache = object : android.util.LruCache<ArtKey, ImageBitmap>(ArtworkCacheBytes) {
    override fun sizeOf(key: ArtKey, value: ImageBitmap) = value.width * value.height * 4
}

/** The visible art stays on screen. Only copies kept for reuse are released. */
internal fun trimArtwork() = artworkCache.evictAll()

/** The most a full-strength gradient may cover the page color, so text stays readable. */
internal fun gradientLimit(dark: Boolean) = if (dark) .56f else .65f

// Compose lerp works in Oklab, where a faint tint over pure black rounds away to nothing.
private fun Color.over(page: Color, amount: Float) = copy(alpha = amount).compositeOver(page)

/** [base] fills the page, [stops] color the gradients and [tint] draws the pattern lines. */
internal data class ArtColors(val base: List<Color>, val stops: List<Color> = emptyList(), val tint: Color = Color.Unspecified)

private fun colors(vararg values: Long) = values.map { Color(it) }

/** Without a [source] this returns the original artwork colors. Otherwise every shade comes from it. */
internal fun artColors(style: AppBackground, dark: Boolean, ink: Color, source: Color?): ArtColors {
    if (source == null) return when (style) {
        AppBackground.AmbientMesh -> if (dark) ArtColors(colors(0xFF071C4D, 0xFF182B83, 0xFF010731),
            colors(0xFF2468FF, 0xFFA857FC, 0xFF885CEA, 0xFFDD586F, 0xFFEC6DCC, 0xFF7285DE, 0xFFEF9089))
            else ArtColors(colors(0xFFE4EDFF, 0xFFD3D5FF, 0xFFF3F6FF),
                colors(0xFF8DB7FF, 0xFFBD93EF, 0xFFBA9AEA, 0xFFFFAEAB, 0xFFFFADDE, 0xFFA5B6E8, 0xFFFFD6AF))
        AppBackground.AuroraGlow -> ArtColors(listOf(ink),
            if (dark) colors(0xFF101942, 0xFF1A2055, 0xFF573891, 0xFFBA5799, 0xFFFF7087, 0xFFFFAC77)
            else colors(0xFFF5F6FF, 0xFFECEBFF, 0xFFC8BAF5, 0xFFDAA1E5, 0xFFFFA5AA, 0xFFFFD5A4))
        AppBackground.DottedGrid -> ArtColors(colors(if (dark) 0xFF161924 else 0xFFF3F5FB), tint = Color(if (dark) 0xFFBDC9EB else 0xFF505E86))
        AppBackground.TopographicLines -> ArtColors(colors(if (dark) 0xFF090A10 else 0xFFF4F5FA), tint = Color(if (dark) 0xFFD3DBF4 else 0xFF42527C))
        AppBackground.CircuitPattern -> ArtColors(colors(if (dark) 0xFF151824 else 0xFFF1F4FB), tint = Color(if (dark) 0xFFB9C6E7 else 0xFF354B7B))
        AppBackground.Default -> ArtColors(listOf(ink))
    }
    val hsl = FloatArray(3).also { androidx.core.graphics.ColorUtils.colorToHSL(source.toArgb(), it) }
    // Lean toward violet and pink so warm accents never drift through muddy greens.
    val lean = if ((285f - hsl[0] + 360f) % 360f <= 180f) 1f else -1f
    // Neighboring hues give the gradients depth. The luminance bound keeps text readable over yellows and greens.
    fun shade(turn: Float, light: Float): Color {
        val shifted = Color.hsl((hsl[0] + turn * lean + 360f) % 360f, hsl[1].coerceAtMost(.85f), light)
        var mixed = shifted
        var step = 0f
        while (step < 1f && if (dark) mixed.luminance() > .42f else mixed.luminance() < .52f) {
            step += .04f
            mixed = lerp(shifted, if (dark) Color.Black else Color.White, step.coerceAtMost(1f))
        }
        return mixed
    }
    fun wash(amount: Float) = source.over(ink, amount)
    return when (style) {
        AppBackground.AmbientMesh -> ArtColors(
            if (dark) listOf(wash(.16f), wash(.28f), wash(.05f)) else listOf(wash(.12f), wash(.18f), wash(.05f)),
            listOf(-14f, 24f, 12f, 44f, 32f, -6f, 52f).map { shade(it, if (dark) .58f else .80f) })
        AppBackground.AuroraGlow -> ArtColors(listOf(ink), listOf(wash(if (dark) .10f else .04f), wash(if (dark) .16f else .08f)) +
            if (dark) listOf(shade(0f, .38f), shade(16f, .52f), shade(32f, .62f), shade(48f, .70f))
            else listOf(shade(0f, .86f), shade(16f, .82f), shade(32f, .80f), shade(48f, .84f)))
        else -> ArtColors(listOf(wash(if (dark) .07f else .05f)),
            tint = Color.hsl(hsl[0], hsl[1].coerceAtMost(.75f), if (dark) .82f else .34f))
    }
}

// Elliptical pools of color overlap across the central diagonal, fading to deep blue at the edges.
private fun mesh(size: Size, colors: ArtColors): Artwork {
    val base = Brush.verticalGradient(colors.base)
    data class Pool(val center: Offset, val brush: Brush, val aspect: Float)
    fun pool(x: Float, y: Float, rx: Float, ry: Float, stop: Int): Pool {
        val c = colors.stops[stop]
        val center = Offset(x * size.width, y * size.height)
        val radius = rx * size.width
        val fade = Brush.radialGradient(
            0f to c, .34f to c.copy(alpha = .78f), .7f to c.copy(alpha = .27f),
            1f to c.copy(alpha = 0f), center = center, radius = radius,
        )
        return Pool(center, fade, ry * size.height / radius)
    }
    val pools = listOf(
        pool(-.14f, .27f, .88f, .38f, 0),
        pool(.08f, .39f, .95f, .36f, 1),
        pool(.98f, .56f, .82f, .29f, 2),
        pool(.83f, .50f, .66f, .22f, 3),
        pool(.25f, .412f, .68f, .226f, 4),
        pool(.5f, .51f, .69f, .22f, 5),
        pool(.48f, .446f, .60f, .162f, 6),
    )
    return {
        drawRect(base)
        for (p in pools) scale(1f, p.aspect, p.center) {
            drawCircle(p.brush, radius = size.width, center = p.center)
        }
    }
}

// A broad dark oval leaves two curved bands of coral and violet at the ends of the screen.
private fun aurora(size: Size, colors: ArtColors): Artwork {
    val stops = listOf(0f, .50f, .68f, .80f, .865f, .94f)
    val radius = size.width * 1.26f
    val gradient = Brush.radialGradient(
        *stops.mapIndexed { i, stop -> stop to colors.stops[i] }.toTypedArray(),
        center = size.center, radius = radius,
    )
    val sy = .548f * size.height / radius
    return {
        scale(1f, sy, size.center) {
            drawRect(gradient, Offset(0f, size.center.y - radius), Size(size.width, 2 * radius))
        }
    }
}

private fun dots(size: Size, colors: ArtColors, zoom: Float, swatch: Boolean): Artwork {
    val spacing = max(size.minDimension, size.maxDimension / 2.5f) / (if (swatch) 15f else 46f) * zoom
    val columns = ceil(size.width / spacing).toInt()
    val rows = ceil(size.height / spacing).toInt()
    val points = buildList<Offset> {
        for (j in 0 until rows) for (i in 0 until columns) {
            add(Offset((i + .5f) * spacing, (j + .5f) * spacing))
        }
    }
    return {
        drawRect(colors.base.first())
        drawPoints(points, PointMode.Points, colors.tint.copy(alpha = if (swatch) .31f else .17f),
            strokeWidth = spacing * .18f, cap = StrokeCap.Round)
    }
}

// Sample a warped height field. Interpolate contour crossings inside each triangle to
// keep the lines continuous through saddles, bends and isolated closed summits.
private fun contours(size: Size, colors: ArtColors, zoom: Float, swatch: Boolean): Artwork {
    val unit = max(size.minDimension, size.maxDimension / 2.5f)
    val step = unit / if (swatch) 46 else 96
    val cols = ceil(size.width / step).toInt() + 1
    val rows = ceil(size.height / step).toInt() + 1
    val frequency = (if (swatch) 2.5 else 5.2) * step / unit / zoom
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
    return {
        drawRect(colors.base.first())
        drawPath(path, colors.tint.copy(alpha = if (swatch) .25f else .155f), style = stroke)
    }
}

// Parallel traces with 45-degree elbows and hollow plated contacts, in board coordinates.
private fun circuit(size: Size, colors: ArtColors, zoom: Float, swatch: Boolean): Artwork {
    val unit = max(size.minDimension, size.maxDimension / 2.25f) / (if (swatch) 220f else 400f) * zoom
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
            // A smaller pattern shows more of the board, so carry its outer traces off the screen.
            if (zoom < 1f && i == steps.size - 2 && abs(steps[i + 1]) >= 170f) py += height * sign(steps[i + 1])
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
    val color = colors.tint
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
        drawRect(colors.base.first())
        scale(unit, unit, Offset.Zero) {
            drawPath(traces, tracks, style = line)
            drawPath(contacts, pads, style = ring)
        }
    }
}
