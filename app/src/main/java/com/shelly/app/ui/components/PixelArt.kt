package com.shelly.app.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.theme.ShellColors
import kotlin.math.floor

internal fun Modifier.sectionMarker(tint: Color) = drawBehind {
    val u = 3.dp.toPx()
    val start = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - 3*u
    for (i in 0..2) drawRect(tint.copy(alpha = 1f - i*.25f),
        Offset(start + i*u, center.y + (.5f-i)*u), Size(u, u))
}.padding(start = 14.dp)

// The small sprite keeps a one-pixel outline and drops the eye highlights at banner sizes.
private val buddy = listOf(
    "            ########",
    "         ##############",
    "       ####+++++++++a####",
    "      ##+++++aasssssaaaa##",
    "     ##+++aaaassaaassaaas##",
    "    ##++aaaaassaaaaassaaas##",
    "   ##++aa**aassaassassaaaas##",
    "   #++aa**aaassaaasassaaaaas#",
    "  ##++a**aaaaasssssassaaaaas##",
    "  #aaaa*aaaaaaaaaaassaaaaaass#",
    " ##aaaaaaaaa########aaaaaaass##",
    " ##aaaaaa##############aaaass##",
    " #aaaaa####bbbbbbbbbb####aaass#",
    " #aaaa##bbbffffffffffbbb##aass#",
    "##aaa##bffffffffffffffffb##ass##",
    "##aa##bffffffffffffffffffb##ss##",
    "##aa#bffffffffffffffffffffb#ss##",
    "##a##ffffeeeffffffffeeeffff##s##",
    "##a##ffffweeffffffffweeffff##s##",
    "##s##ffffeeeffffffffeeeffff##s##",
    " #s##ffffeeeffffffffeeeffff##s#",
    " #s##fpppfffffmffmfffffpppf##s#",
    "  #s##fffffffffmmfffffffff##s#",
    "   #s######ffffffffff######s#",
    "    #s#ffff#ffffffff#ffff#s#",
    "     #ffffff#bbbbbb#ffffff#",
    "     #ffffff########ffffff#",
    "      #bbbb##########bbbb#",
    "       ####          ####",
)
private val miniBuddy = listOf(
    "     ######",
    "   ##aaaaaa##",
    "  #a+aaassaaa#",
    " #a+aaasasaass#",
    " #aaaaaassaass#",
    "#aaaa######aass#",
    "#aa##ffffff##as#",
    "#a#ffffffffff#s#",
    "#a#ffeffffeff#s#",
    "#s#ffeffffeff#s#",
    " #sfppffffppfs#",
    " #s#fffmmfff#s#",
    "  ##bffffffb##",
    "   #ff####ff#",
    "    ##    ##",
)

/** Decorative only. Status text and controls remain separate from the animation. */
@Composable
internal fun ShellBuddy(modifier: Modifier, pose: Pose) {
    val compact = pose.compact
    val sprite = if (compact) miniBuddy else buddy
    val width = if (compact) 16 else 32
    val ink = Color(0xFF28213F)
    val cream = Color(0xFFFFF6E4)
    val accent = ShellColors.Accent
    val shell = if (ShellColors.dark) accent else lerp(accent, Color.White, .58f)
    val shade = if (ShellColors.dark) lerp(accent, ink, .42f) else accent
    val highlight = lerp(shell, Color.White, .62f)
    val motion = ValueAnimator.areAnimatorsEnabled() && !pose.sleepy && !pose.happy
    val phase = if (motion) {
        rememberInfiniteTransition(label = "Shelly").animateFloat(
            0f, 1f, infiniteRepeatable(tween(4400, easing = LinearEasing)), label = "Blink",
        )
    } else rememberUpdatedState(0f)
    val blink = remember(phase) { derivedStateOf { phase.value in .82f.. .852f } }

    val prop = pose.prop
    val columns = maxOf(width, prop.x + prop.rows.maxOf { it.length })
    val rows = maxOf(sprite.size, prop.y + prop.rows.size)
    val sleepTint = if (ShellColors.dark) accent else shade

    Canvas(modifier) {
        // Snap to device pixels where possible, including on low-density displays.
        val scale = minOf(size.width / columns, size.height / rows)
        val cell = if (scale >= 1f) floor(scale) else scale
        val x = floor((size.width - columns * cell) / 2)
        val y = floor((size.height - rows * cell) / 2)
        val closed = pose.sleepy || pose.happy || blink.value
        fun dot(column: Int, row: Int, color: Color) {
            drawRect(color, Offset(x + column * cell, y + row * cell), Size(cell, cell))
        }
        sprite.forEachIndexed { row, pixels ->
            pixels.forEachIndexed pixelLoop@{ col, pixel ->
                val color = when (pixel) {
                    '#' -> ink
                    'a' -> shell
                    's' -> shade
                    '+' -> highlight
                    '*' -> Color.White
                    'f' -> cream
                    'b' -> Color(0xFFF4D6C1)
                    'p' -> Color(0xFFFFA7A0)
                    'm' -> if (pose.sleepy && row == 21) cream else ink
                    'e' -> if (closed) cream else ink
                    'w' -> if (closed) cream else Color.White
                    else -> return@pixelLoop
                }
                dot(col, row, color)
            }
        }
        if (closed) {
            val eye = if (compact) 5 else 10
            val row = if (compact) 9 else 19
            for (center in listOf(eye, width - eye - 1)) {
                dot(center - 1, row, ink)
                dot(center + 1, row, ink)
                val curve = when {
                    pose.happy -> -1
                    pose.sleepy -> 1
                    else -> 0
                }
                dot(center, row + curve, ink)
            }
        }
        prop.rows.forEachIndexed { row, pixels ->
            pixels.forEachIndexed propLoop@{ col, pixel ->
                val color = when (pixel) {
                    '#' -> ink
                    '*' -> Color.White
                    'd' -> Color(0xFF373352)
                    'h' -> Color(0xFFDBC6FF)
                    'g' -> Color(0xFFFFCC67)
                    'y' -> Color(0xFFDC893E)
                    'm' -> Color(0xFF6DE2BA)
                    'r' -> Color(0xFFFF727F)
                    'f' -> cream
                    's' -> shade
                    'b' -> Color(0xFFECC99F)
                    'a' -> sleepTint
                    else -> return@propLoop
                }
                dot(prop.x + col, prop.y + row, color)
            }
        }
    }
}

/** Indeterminate work only. Transfers with known progress retain their measured bar. */
@Composable
internal fun PixelLoader(modifier: Modifier = Modifier) {
    val tint = ShellColors.Accent
    val phase = if (ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label = "Loading").animateFloat(
            0f, 8f, infiniteRepeatable(tween(880, easing = LinearEasing)), label = "Pixel",
        )
    } else rememberUpdatedState(0f)
    val active = remember(phase) { derivedStateOf { phase.value.toInt() } }
    Canvas(modifier.size(32.dp).progressSemantics()) {
        val unit = size.minDimension / 8f
        val dot = Size(2 * unit, 2 * unit)
        for (i in 0..7) {
            val x = when (i) { 0, 4 -> 3; 1, 2, 3 -> 6; else -> 0 }
            val y = when (i) { 2, 6 -> 3; 3, 4, 5 -> 6; else -> 0 }
            val distance = (active.value - i + 8) % 8
            drawRect(tint.copy(alpha = 1f - distance * .11f), Offset(x * unit, y * unit), dot)
        }
    }
}
