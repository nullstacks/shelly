package com.shelly.app.ui.design

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.glassEdge
import com.shelly.app.ui.theme.ShellColors
import com.shelly.app.ui.theme.ShellPalette
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collectLatest

private const val LongestStep = 32_000_000L

/** The highlight of navigation bars. What is chosen also changes color. */
internal val ShellPalette.selectionFill get() = if (dark) lerp(Raised, TextHi, .14f) else lerp(Surface, Raised, .8f)

/**
 * One highlight that slides between the items of a bar. Only a new choice moves it: when the bar is laid out again,
 * the highlight stays on its item. Its speed follows Settings, like every other animation.
 */
@Stable
internal class SlidingSelection {
    internal val places = mutableStateMapOf<Any, Rect>()
    internal var area: LayoutCoordinates? = null
    internal var current by mutableStateOf<Any?>(null)
    private var from by mutableStateOf<Rect?>(null)
    private var progress by mutableFloatStateOf(1f)
    private var started = false

    /** Where the highlight is now. Null while its item isn't laid out, as in a list that scrolled past it. */
    val shown: Rect? get() = current?.let(places::get)?.let { to -> from?.let { lerp(it, to, progress) } ?: to }
    /** Without a place to come from, it fades in where it belongs. */
    val alpha get() = if (from == null) progress.coerceIn(0f, 1f) else 1f

    internal fun choose(next: Any?) {
        if (started && next == current) return
        from = shown
        progress = if (started) 0f else 1f
        current = next
        started = true
    }

    internal suspend fun slide() {
        if (progress == 1f) return
        val scale = currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f
        val move = TargetBasedAnimation(spring(.84f, 480f, .001f), Float.VectorConverter, progress, 1f)
        // The page that opens can hold up a frame for longer than the whole slide. Wait for it instead of skipping ahead.
        var played = 0L
        var last = 0L
        while (scale > 0f && played < move.durationNanos) {
            withFrameNanos { now ->
                if (last != 0L) played += ((now - last).coerceAtMost(LongestStep) / scale).toLong()
                last = now
                progress = move.getValueFromNanos(played)
            }
        }
        progress = 1f
        from = null
    }
}

@Composable
internal fun rememberSelection(selected: Any?): SlidingSelection {
    val selection = remember { SlidingSelection() }
    // Before this frame is drawn, so the highlight never shows at its new place first.
    SideEffect { selection.choose(selected) }
    LaunchedEffect(selection) { snapshotFlow { selection.current }.collectLatest { selection.slide() } }
    return selection
}

/** Goes on the bar that holds the items. [rest] fills the items that aren't chosen, below the highlight. */
@Composable
internal fun Modifier.slidingSelection(selection: SlidingSelection, fill: Color = ShellColors.selectionFill, shape: Shape = CircleShape, rest: Color = Color.Transparent): Modifier {
    val edge = glassEdge()
    return onPlaced { selection.area = it }.drawBehind {
        if (rest.alpha > 0f) for (place in selection.places.values) piece(place, shape, SolidColor(rest), 1f)
        selection.shown?.let { piece(it, shape, SolidColor(fill), selection.alpha, edge) }
    }
}

private fun DrawScope.piece(place: Rect, shape: Shape, fill: Brush, alpha: Float, edge: Brush? = null) {
    val width = .75.dp.toPx()
    translate(place.left, place.top) {
        val outline = shape.createOutline(Size(place.width.coerceAtLeast(0f), place.height.coerceAtLeast(0f)), layoutDirection, this)
        drawOutline(outline, fill, alpha)
        if (edge != null) drawOutline(outline, edge, alpha * .7f, Stroke(width))
    }
}

/** Goes on each item, at the spot in its modifiers where the highlight should reach. */
@Composable
internal fun Modifier.selectionItem(selection: SlidingSelection, key: Any): Modifier {
    DisposableEffect(selection, key) { onDispose { selection.places.remove(key) } }
    return onGloballyPositioned { item ->
        val area = selection.area
        if (area != null && area.isAttached && item.isAttached) {
            // This also runs while the page scrolls, when nothing moved within the bar.
            val place = area.localBoundingBoxOf(item, clipBounds = false)
            if (selection.places[key] != place) selection.places[key] = place
        }
    }
}
