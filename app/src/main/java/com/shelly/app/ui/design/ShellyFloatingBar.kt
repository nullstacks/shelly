package com.shelly.app.ui.design

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.GlassSurface
import com.shelly.app.ui.components.LocalOnGlass

/**
 * The buttons of a page, floating over it: a circle for one, a pill for more. Buttons keep their 48.dp to touch, and
 * the bar is drawn a little smaller. It isn't there while it has no buttons.
 */
@Composable
internal fun ShellyFloatingBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    if (LocalOnGlass.current) return Row(modifier, verticalAlignment = Alignment.CenterVertically, content = content)
    Box(modifier.layout { measurable, constraints ->
        val bar = measurable.measure(constraints)
        if (bar.width == 0) layout(0, 0) {} else layout(bar.width, bar.height) { bar.placeRelative(0, 0) }
    }) {
        GlassSurface(Modifier.matchParentSize().padding(2.dp), CircleShape) { Spacer(Modifier.fillMaxSize()) }
        CompositionLocalProvider(LocalOnGlass provides true) {
            Row(verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}

/** Softens the line where a page scrolls away below its floating buttons. */
internal fun Modifier.fadeUnderBar(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val end = 12.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), endY = end), size = size.copy(height = end), blendMode = BlendMode.DstIn)
}
