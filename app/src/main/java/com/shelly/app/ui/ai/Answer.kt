package com.shelly.app.ui.ai

import com.shelly.app.ui.design.*

import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.ShellIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.theme.*

internal fun canInsert(text: String) = text.isNotBlank() && text.none {
    it.isISOControl() || it == '\u2028' || it == '\u2029' || Character.getType(it) == Character.FORMAT.toInt()
}

internal data class AnswerBlock(val text: String, val language: String? = null, val closed: Boolean = true)

// Render locally. No HTML, remote images, links or model-supplied actions are executed.
internal fun answerBlocks(answer: String): List<AnswerBlock> = buildList {
    val lines = mutableListOf<String>()
    var language: String? = null
    var fence = ""
    fun flush(closed: Boolean) {
        if (lines.isNotEmpty()) add(AnswerBlock(lines.joinToString("\n"), language, closed))
        lines.clear()
    }
    for (line in answer.lineSequence()) {
        val trimmed = line.trim()
        if (language == null && (trimmed.startsWith("```") || trimmed.startsWith("~~~"))) {
            flush(true)
            fence = trimmed.take(3)
            language = trimmed.drop(3).trim().take(24)
        } else if (language != null && trimmed == fence) {
            flush(true)
            language = null
        } else if (language == null && trimmed.isEmpty()) flush(true)
        else lines.add(line)
    }
    flush(language == null)
}

private val bullet = Regex("""^[-*] """)
private val inline = Regex("""`([^`\n]+)`|\*\*([^*\n]+)\*\*|\*([^*\n]+)\*""")
private fun prose(text: String, accent: Color) = buildAnnotatedString {
    text.lines().forEachIndexed { index, raw ->
        if (index > 0) append('\n')
        val heading = raw.startsWith("#")
        val line = if (heading) raw.trimStart('#', ' ') else raw.replaceFirst(bullet, "• ")
        withStyle(SpanStyle(fontWeight = if (heading) FontWeight.Bold else null)) {
            var start = 0
            inline.findAll(line).forEach { token ->
                append(line.substring(start, token.range.first))
                val style = when {
                    token.groups[1] != null -> SpanStyle(color = accent, fontFamily = Mono)
                    token.groups[2] != null -> SpanStyle(fontWeight = FontWeight.Bold)
                    else -> SpanStyle(fontStyle = FontStyle.Italic)
                }
                withStyle(style) { append(token.groupValues.drop(1).first { it.isNotEmpty() }) }
                start = token.range.last + 1
            }
            append(line.substring(start))
        }
    }
}

private val tokens = Regex("""#[^\n]*|"[^"\n]*"|'[^'\n]*'|[$][\w{}]+|--?[\w-]+|\b(if|then|else|fi|for|in|do|done|while|function|export|return|def|import|true|false)\b|[|&;<>]+""")

private fun highlight(code: String, palette: ShellPalette) = buildAnnotatedString {
    append(code)
    tokens.findAll(code).forEach {
        val tint = when (it.value.first()) {
            '#' -> palette.Offline
            '\'', '"' -> palette.Online
            '$' -> palette.Amber
            '-' -> palette.Sky
            else -> palette.Lilac
        }
        addStyle(SpanStyle(color = tint), it.range.first, it.range.last + 1)
    }
}

@Composable
internal fun Answer(
    text: String, complete: Boolean, onSave: (String) -> Unit,
    onInsert: ((String) -> Unit)?, onRun: ((String) -> Unit)?, notify: (String) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val palette = ShellColors
    val accent = palette.Accent
    val blocks = remember(text) { answerBlocks(text) }
    blocks.forEach { block ->
        val code = block.text
        if (block.language == null) {
            SelectionContainer {
                Text(remember(code, accent) { prose(code, accent) }, style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            Surface(shape = ControlShape, color = ShellColors.Surface, border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder)) {
                Column {
                    val actions = complete && block.closed
                    val insert = onInsert?.takeIf { actions && canInsert(code) }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val compact = insert != null && onRun != null && maxWidth < 315.dp * LocalDensity.current.fontScale
                        Column {
                            Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(block.language.ifBlank { "Code" }, Modifier.weight(1f),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = ShellColors.TextLo, style = MaterialTheme.typography.labelMedium)
                                if (actions) {
                                    ShellyIconButton({ clipboard.setText(AnnotatedString(code)); notify("Code copied") }) {
                                        ShellIcon(ShellIcons.ContentCopy, "Copy code", Modifier.size(19.dp))
                                    }
                                    ShellyIconButton({ onSave(code) }, enabled = code.isNotBlank()) {
                                        ShellIcon(ShellIcons.BookmarkAdd, "Save as snippet", Modifier.size(21.dp))
                                    }
                                }
                                if (!compact && insert != null) CommandActions(code, insert, onRun)
                            }
                            if (compact) {
                                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                                    CommandActions(code, insert, onRun)
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = CardBorder)
                    SelectionContainer {
                        Text(remember(code, palette) { highlight(code, palette) },
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(14.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono))
                    }
                    if (complete && onInsert != null && !canInsert(code)) {
                        Text(if (onRun == null) "Only single-line commands can be inserted." else "Only single-line commands can be inserted or run.", Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandActions(code: String, insert: (String) -> Unit, run: ((String) -> Unit)?) {
    ShellyTextButton({ insert(code) }) { Text("Insert") }
    if (run != null) {
        ShellySecondaryButton(
            { run(code) }, Modifier.padding(start = 4.dp, end = 8.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
        ) {
            ShellIcon(ShellIcons.compact(ShellIcons.PlayArrow), null, Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Run")
        }
    }
}
