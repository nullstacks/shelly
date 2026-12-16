package com.shelly.app.ui.terminal

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val PreviewRows = 7
private const val PreviewColumns = 100
internal const val SessionPreviewMaxChars = PreviewRows * (PreviewColumns + 1)

/** xterm has already parsed escape sequences. Also exclude control and bidi markup from this view. */
internal fun safeSessionPreview(raw: String): String {
    if (raw.length > SessionPreviewMaxChars) return ""
    return raw.split('\n').take(PreviewRows).joinToString("\n") { line ->
        line.filterNot {
            it.isISOControl() || it in '\u202a'..'\u202e' ||
                it in '\u2066'..'\u2069' || it in "\u200e\u200f\u061c"
        }.take(PreviewColumns).trimEnd()
    }.trimEnd()
}

@Composable
internal fun TerminalPreviewText(text: String, theme: TerminalPalette) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 92.dp, max = 126.dp).clipToBounds()
            .clearAndSetSemantics { contentDescription = "Read-only terminal preview" }
            .testTag("terminal-session-preview").padding(start = 11.dp, end = 11.dp, top = 10.dp, bottom = 5.dp),
        contentAlignment = Alignment.TopStart,
    ) {
        Text(text, color = theme.foreground, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp,
            style = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Ltr),
            maxLines = PreviewRows, softWrap = false, overflow = TextOverflow.Clip)
    }
}
