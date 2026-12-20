package com.shelly.app.ui.components

import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.shelly.app.data.IconStyle
import com.shelly.app.ui.theme.LocalIconStyle

/** Resolve the style where the glyph is rendered, including icons supplied by saved shortcuts. */
@Composable
internal fun ShellIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    style: IconStyle = LocalIconStyle.current,
    classic: (() -> ImageVector)? = null,
) {
    val vector = when (style) {
        IconStyle.Pixel -> imageVector
        IconStyle.Classic -> classic?.invoke() ?: ClassicIcons.resolve(imageVector)
    }
    Icon(vector, contentDescription, modifier, tint)
}
