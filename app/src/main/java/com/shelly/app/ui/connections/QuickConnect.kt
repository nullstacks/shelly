package com.shelly.app.ui.connections

import com.shelly.app.ui.design.*

import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.ShellIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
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
        shape = CardShape, color = ShellColors.Surface,
        border = BorderStroke(androidx.compose.ui.unit.Dp.Hairline, com.shelly.app.ui.components.CardBorder),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = CardInset, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShellIcon(ShellIcons.compact(ShellIcons.Bolt), null, Modifier.size(18.dp), tint = accent)
                Text("Quick connect", style = MaterialTheme.typography.titleMedium,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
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
                        else -> Color.Transparent
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).background(ShellColors.Ink, ControlShape)
                            .border(if (focused || message != null) 1.5.dp else 1.dp, border, ControlShape).padding(start = 14.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ShellIcon(ShellIcons.Prompt, null, Modifier.size(24.dp), tint = accent)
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
                            ShellyIconButton({
                                val text = runCatching { clipboard.getText()?.text.orEmpty().trim() }.getOrDefault("")
                                if (parseSshTarget(text) != null && text.none { it.isISOControl() }) update(text)
                                else pasteError = true
                            }) { ShellIcon(ShellIcons.ContentPaste, "Paste SSH address", Modifier.size(20.dp), tint = ShellColors.TextLo) }
                        } else {
                            ShellyIconButton({ update("") }) { ShellIcon(ShellIcons.compact(ShellIcons.Close), "Clear connection input", Modifier.size(18.dp)) }
                            ShellyFilledIconButton(connect, enabled = input.isNotBlank(), shape = androidx.compose.foundation.shape.CircleShape) {
                                ShellIcon(ShellIcons.ArrowForward, action, Modifier.size(22.dp))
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
