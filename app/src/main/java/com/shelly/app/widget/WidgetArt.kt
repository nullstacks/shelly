package com.shelly.app.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ImageProvider
import com.shelly.app.data.OsType
import com.shelly.app.ui.components.IconTokens
import com.shelly.app.ui.components.symbol

/**
 * Widgets have no canvas, so shapes are drawn to small bitmaps. Everything except server artwork is white and
 * tinted by the widget, which lets the launcher switch between light and dark. Equal bitmaps are shared.
 */
internal object WidgetArt {
    private val cache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    private fun draw(context: Context, key: String, width: Dp, height: Dp, block: Canvas.(Float, Float) -> Unit): ImageProvider {
        val density = context.resources.displayMetrics.density
        val w = (width.value * density).toInt().coerceIn(1, 1600)
        val h = (height.value * density).toInt().coerceIn(1, 1000)
        val name = "$key/$w/$h"
        val bitmap = synchronized(cache) {
            cache.get(name) ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                Canvas(it).block(w.toFloat(), h.toFloat())
                cache.put(name, it)
            }
        }
        return ImageProvider(bitmap)
    }

    fun icon(context: Context, icon: ImageVector, size: Dp = 22.dp): ImageProvider =
        draw(context, "icon/${icon.name}/${icon.hashCode()}", size, size) { w, _ -> vector(icon, w, android.graphics.Color.WHITE) }

    fun system(context: Context, os: OsType, size: Dp): ImageProvider = draw(context, "os/${os.name}", size, size) { w, h ->
        val (symbol, rgb) = os.symbol()
        val color = Color(rgb)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() }
        drawRoundRect(RectF(0f, 0f, w, h), w * .27f, h * .27f, paint)
        val inner = w * IconTokens.brandScale
        translate((w - inner) / 2, (h - inner) / 2)
        vector(symbol, inner, if (color.luminance() > .42f) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    }

    /** A ring filled clockwise from the top. Use 100 for its track. */
    fun ring(context: Context, percent: Int, size: Dp): ImageProvider {
        val amount = percent.coerceIn(0, 100)
        return draw(context, "ring/$amount", size, size) { w, h ->
            val stroke = w * .1f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
            }
            if (amount > 0) drawArc(RectF(stroke / 2, stroke / 2, w - stroke / 2, h - stroke / 2), -90f, amount * 3.6f, false, paint)
        }
    }

    /** One bar per reading, newest at the right. [track] draws the full-height slots behind them. */
    fun bars(context: Context, values: List<Int>, slots: Int, width: Dp, height: Dp, track: Boolean): ImageProvider {
        val key = if (track) "track/$slots" else "bars/$slots/${values.joinToString(",")}"
        return draw(context, key, width, height) { w, h ->
            val step = w / slots
            val bar = step * .62f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
            val shown = if (track) List(slots) { 100 } else values.takeLast(slots)
            val first = slots - shown.size
            shown.forEachIndexed { index, value ->
                val left = (first + index) * step + (step - bar) / 2
                val top = h - (h * value.coerceIn(0, 100) / 100f).coerceAtLeast(bar)
                drawRoundRect(RectF(left, top.coerceAtLeast(0f), left + bar, h), bar / 2, bar / 2, paint)
            }
        }
    }

    private fun Canvas.vector(icon: ImageVector, size: Float, color: Int) {
        save()
        scale(size / icon.viewportWidth, size / icon.viewportHeight)
        group(icon.root, color)
        restore()
    }

    private fun Canvas.group(group: VectorGroup, color: Int) {
        save()
        translate(group.translationX + group.pivotX, group.translationY + group.pivotY)
        rotate(group.rotation)
        scale(group.scaleX, group.scaleY)
        translate(-group.pivotX, -group.pivotY)
        for (node in group) when (node) {
            is VectorGroup -> group(node, color)
            is VectorPath -> {
                val path = PathParser().addPathNodes(node.pathData).toPath().apply { fillType = node.pathFillType }.asAndroidPath()
                if (node.fill.visible) drawPath(path, paint(color, node.fillAlpha))
                if (node.stroke.visible && node.strokeLineWidth > 0f) drawPath(path, paint(color, node.strokeAlpha).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = node.strokeLineWidth
                    strokeCap = if (node.strokeLineCap == StrokeCap.Round) Paint.Cap.ROUND else Paint.Cap.BUTT
                    strokeJoin = if (node.strokeLineJoin == StrokeJoin.Round) Paint.Join.ROUND else Paint.Join.MITER
                })
            }
        }
        restore()
    }

    private val androidx.compose.ui.graphics.Brush?.visible get() = this != null && (this as? SolidColor)?.value?.alpha != 0f

    private fun paint(color: Int, alpha: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.alpha = (alpha * 255).toInt()
    }
}
