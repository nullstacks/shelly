package com.shelly.app.ui.connections

import com.shelly.app.ui.components.ShellIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.parseSshTarget
import com.shelly.app.ui.theme.*

@Composable
internal fun QuickConnect(
    input: String,
    update: (String) -> Unit,
    action: String,
    error: String?,
    connect: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val accent = ShellColors.Accent
    var focused by remember { mutableStateOf(false) }
    var pasteError by remember(input) { mutableStateOf(false) }
    val message = if (pasteError) "Copy an SSH command or host address first." else error
    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp), color = ShellColors.Surface,
        border = BorderStroke(1.dp, accent.copy(alpha = .22f)),
    ) {
        Column(
            Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(ShellColors.Surface, ShellColors.AccentSurface)))
                .shellContours(accent, ShellColors.Sky).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(ShellIcons.Bolt, null, Modifier.size(20.dp), tint = accent)
                Text("Quick connect", style = MaterialTheme.typography.titleLarge)
            }
            BasicTextField(
                value = input, onValueChange = update,
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = "Search hosts or enter an SSH command" },
                singleLine = true,
                cursorBrush = SolidColor(accent),
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono, color = ShellColors.TextHi),
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { if (input.isNotBlank()) connect() }),
                decorationBox = { field ->
                    val border = when {
                        message != null -> ShellColors.Danger
                        focused -> accent
                        else -> ShellColors.Outline
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).background(ShellColors.Ink, ControlShape)
                            .border(1.dp, border, ControlShape).padding(start = 14.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(ShellIcons.Prompt, null, Modifier.size(24.dp), tint = accent)
                        Box(Modifier.weight(1f).padding(start = 10.dp), contentAlignment = Alignment.CenterStart) {
                            if (input.isEmpty()) Text(
                                when {
                                    androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360 ||
                                        androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f -> "user@host"
                                    focused -> "ssh user@host -p 22"
                                    else -> "Find host or enter user@host"
                                },
                                style = MaterialTheme.typography.bodyMedium, color = ShellColors.TextLo,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            field()
                        }
                        if (input.isEmpty()) {
                            IconButton({
                                val text = runCatching { clipboard.getText()?.text.orEmpty().trim() }.getOrDefault("")
                                if (parseSshTarget(text) != null && text.none { it.isISOControl() }) update(text)
                                else pasteError = true
                            }) { Icon(ShellIcons.ContentPaste, "Paste SSH address", Modifier.size(20.dp), tint = ShellColors.TextLo) }
                        } else {
                            IconButton({ update("") }) { Icon(ShellIcons.Close, "Clear connection input", Modifier.size(18.dp)) }
                            FilledIconButton(connect, enabled = input.isNotBlank(), shape = CircleShape) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, action, Modifier.size(22.dp))
                            }
                        }
                    }
                },
            )
            if (message != null) Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = ShellColors.Danger, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** The shell motif is decorative and cached. Keep it away from the text and touch targets. */
private fun Modifier.shellContours(accent: Color, sky: Color) = drawWithCache {
    val radius = minOf(size.width * .25f, 100.dp.toPx())
    val pivot = Offset(size.width - radius * .55f, radius * .74f)
    val paths = (0..26).map { i ->
        val t = i / 26f
        val r = radius * (.38f + .92f * t)
        val shift = Offset(-radius * t * .38f, radius * .24f * t)
        Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(pivot + shift, r))
        }
    }
    val brush = Brush.horizontalGradient(
        listOf(Color.Transparent, accent.copy(alpha = .42f), sky.copy(alpha = .88f)),
        size.width - radius * 2.1f, size.width,
    )
    val stroke = Stroke(width = 1.dp.toPx())
    onDrawBehind { paths.forEach { drawPath(it, brush, style = stroke) } }
}
