package com.shelly.app.session

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import com.shelly.app.data.agents.AgentKind
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.agents.agentIcon
import com.shelly.app.ui.agents.agentTint
import com.shelly.app.ui.theme.AppAccent

/** The accent from Settings, for the parts of a notification that Android tints. */
internal fun noticeAccent(context: Context): Int {
    val accent = AppAccent.from(runCatching { ServiceLocator.repo.settings.value.accent }.getOrDefault("Sky"))
    return if (accent == AppAccent.Wallpaper && Build.VERSION.SDK_INT >= 31) context.getColor(android.R.color.system_accent1_200) else accent.color.toArgb()
}

/** The agent's mark on a disc, for a notification's large icon. */
internal fun agentLogo(context: Context, kind: AgentKind): Bitmap {
    val size = (48 * context.resources.displayMetrics.density).toInt().coerceAtLeast(24)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = agentTint(kind).toArgb() })
    val icon = agentIcon(kind)
    val scale = size * .58f / icon.viewportWidth
    canvas.translate(size * .21f, size * .21f)
    canvas.scale(scale, scale)
    canvas.drawVector(icon.root)
    return bitmap
}

private fun Canvas.drawVector(group: VectorGroup) {
    for (node in group) when (node) {
        is VectorGroup -> drawVector(node)
        is VectorPath -> {
            val path = PathParser().addPathNodes(node.pathData).toPath().apply { fillType = node.pathFillType }.asAndroidPath()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
            if (node.fill != null) drawPath(path, paint.apply { alpha = (node.fillAlpha * 255).toInt() })
            if (node.stroke != null) drawPath(path, paint.apply {
                style = Paint.Style.STROKE
                alpha = (node.strokeAlpha * 255).toInt()
                strokeWidth = node.strokeLineWidth
                strokeCap = if (node.strokeLineCap == StrokeCap.Round) Paint.Cap.ROUND else Paint.Cap.BUTT
                strokeJoin = Paint.Join.ROUND
            })
        }
    }
}
