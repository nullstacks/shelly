package com.shelly.app.ui.terminal

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.design.ShellyMotion
import com.shelly.app.ui.design.ShellyTextButton
import kotlin.math.abs
import kotlin.random.Random

private const val Columns = 23
private const val Rows = 16
private const val CellDp = 212f / 17f

@Composable
internal fun ShellyConnectionRain(
    status: TerminalStatus,
    palette: TerminalPalette,
    modifier: Modifier = Modifier,
    local: Boolean = false,
    cancel: () -> Unit,
) {
    val connecting = status.connecting && !status.connected
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(connecting) {
        if (connecting) delay(180)
        shown = connecting
    }
    AnimatedVisibility(
        visible = connecting && shown,
        modifier = modifier,
        enter = EnterTransition.None,
        exit = fadeOut(ShellyMotion.clear),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val color = if (local) com.shelly.app.ui.theme.ShellColors.Online else palette.green
            Box(Modifier.weight(1f, fill = false).size(287.dp, 202.dp), contentAlignment = Alignment.Center) {
                ShellyGlyphRain(color, palette.foreground, Modifier.fillMaxSize(), scatter = status.retrying)
                if (local) {
                    val prompt = remember { Animatable(0f) }
                    LaunchedEffect(prompt) { prompt.animateTo(1f, tween(320)) }
                    Text(">_", Modifier.graphicsLayer {
                        alpha = prompt.value
                        translationY = (1f - prompt.value) * -12.dp.toPx()
                    }, color = color, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.headlineMedium)
                }
            }
            // Drop the action on the first connected frame, even while the last digits fade.
            if (connecting) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(status.message, Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite },
                        color = palette.foreground, style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace)
                    ShellyTextButton(cancel, Modifier.heightIn(min = 48.dp)) {
                        Text("Cancel", color = palette.cursor)
                    }
                }
            } else Spacer(Modifier.height(48.dp))
        }
    }
}

@Composable
internal fun ShellyGlyphRain(color: Color, foreground: Color, modifier: Modifier, glyphs: String = "0123456789", scatter: Boolean = false) {
    // Pick a new silhouette per connection, keeping it stable across recompositions.
    val offsets = remember { (0 until Columns).shuffled() }
    val radii = remember { FloatArray(Columns * 8) { .76f + Random.nextFloat() * .24f } }
    val digits = remember(glyphs) { CharArray(Columns * 10) { glyphs.random() } }
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
    }
    val head = lerp(color, foreground, .65f).toArgb()
    val trail = color.toArgb()
    // Compose's animation clock applies both Shelly's speed and Android's animator scale.
    val phase = rememberInfiniteTransition(label = "SSH").animateFloat(
        0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "Digit rain",
    )
    Canvas(modifier.testTag("connection-rain")) {
        val cell = minOf(CellDp.dp.toPx(), size.width / Columns, size.height / Rows)
        val halfWidth = Columns / 2
        val halfHeight = Rows / 2f
        if (cell <= 0f) return@Canvas
        paint.textSize = cell * .92f
        val canvas = drawContext.canvas.nativeCanvas
        val progress = phase.value
        val spread = if (scatter) kotlin.math.sin(progress * 6f * Math.PI).toFloat() else 0f
        for (column in offsets.indices) {
            val laps = 4 + column * 7 % 5
            val offset = offsets[column].toFloat() / Columns
            val position = progress * laps + offset
            // Ease between random radii so a passing trail never snaps to a new boundary.
            val lap = position.toInt()
            val fraction = position - lap
            val start = radii[column * 8 + lap % laps]
            val end = radii[column * 8 + (lap + 1) % laps]
            val radius = start + (end - start) * fraction
            val u = (column - halfWidth).toFloat() / halfWidth
            val x = u * (halfWidth - 2.2f + 1.8f * abs(u)) + spread * (offset - .5f) * 5f
            for (row in 0 until Rows) {
                val y = row + .5f - halfHeight + (offset - .5f) * .7f
                val distance = (fraction * Rows - y + halfHeight) % Rows
                if (distance > 6f) continue
                val r2 = (x * x / (halfWidth * halfWidth) + y * y / (halfHeight * halfHeight)) / (radius * radius)
                if (r2 >= 1f) continue
                val feather = ((1f - r2) * 1.45f).coerceAtMost(1f)
                paint.color = if (distance < 1f) head else trail
                paint.alpha = ((1f - distance / 6f) * feather * 255).toInt()
                val digit = column * 10 + (row + (position * 10).toInt()) % 10
                canvas.drawText(digits, digit, 1, center.x + x * cell, center.y + (y + .32f) * cell, paint)
            }
        }
    }
}
