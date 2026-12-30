package com.shelly.app.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.shelly.app.data.agents.CodeLine
import com.shelly.app.data.agents.changedSpan
import com.shelly.app.ui.sftp.Syntax
import com.shelly.app.ui.sftp.highlight
import com.shelly.app.ui.theme.*

/** Which part of each changed line is new, by line position. Lines pair up in order inside one change. */
internal fun changeMarks(lines: List<CodeLine>): Map<Int, IntRange> = buildMap {
    var i = 0
    while (i < lines.size) {
        if (lines[i].kind != '-') { i++; continue }
        val from = i
        while (i < lines.size && lines[i].kind == '-') i++
        val middle = i
        while (i < lines.size && lines[i].kind == '+') i++
        for (n in 0 until minOf(middle - from, i - middle)) {
            val before = lines[from + n].text
            val after = lines[middle + n].text
            // Marking a line that is mostly different only adds noise.
            val old = changedSpan(before, after)
            val new = changedSpan(after, before)
            if (old != null) put(from + n, old)
            if (new != null) put(middle + n, new)
        }
    }
}

/** Code reads left to right in every language. */
internal fun TextStyle.leftToRight() = copy(textDirection = TextDirection.Ltr)

/** Keeps a path or command in order inside a right-to-left row, without moving it to the other side. */
internal fun inOrder(text: String) = "\u2066$text\u2069"

@Composable
internal fun ShellyDiffLine(line: CodeLine, mark: IntRange?, syntax: Syntax, modifier: Modifier = Modifier,
    selected: Boolean = false, numbers: Boolean = true, onClick: (() -> Unit)? = null) {
    val palette = ShellColors
    val tint = when (line.kind) { '+' -> palette.Online; '-' -> palette.Danger; else -> Color.Transparent }
    val text = remember(line, mark, syntax, palette) {
        val shown = line.text.replace("\t", "    ")
        val code = highlight(shown.take(2_000), syntax, palette)
        if (mark == null || '\t' in line.text) code else buildAnnotatedString {
            append(code)
            addStyle(SpanStyle(background = tint.copy(alpha = .28f)), mark.first.coerceAtMost(code.length), (mark.last + 1).coerceAtMost(code.length))
        }
    }
    val fill = if (selected) palette.Accent.copy(alpha = .22f) else if (tint == Color.Transparent) tint else tint.copy(alpha = .12f)
    val flash = if (onClick != null && tint != Color.Transparent) {
        remember(line) { androidx.compose.animation.core.Animatable(.13f) }.also {
            LaunchedEffect(it) { it.animateTo(0f, androidx.compose.animation.core.tween(300)) }
        }
    } else null
    val spoken = when (line.kind) { '+' -> "Added"; '-' -> "Removed"; else -> "" }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Row(modifier.fillMaxWidth().background(fill).drawBehind {
            if (flash != null && flash.value > 0f) drawRect(tint, alpha = flash.value)
            drawRect(tint, size = size.copy(width = 3.dp.toPx()))
        }
        .then(if (onClick != null) Modifier.clickable(onClickLabel = "Select line", onClick = onClick) else Modifier)
        .semantics(mergeDescendants = true) {
            stateDescription = spoken
            if (selected) this.selected = true
        }.padding(end = 8.dp)) {
        val small = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 1.5.em).leftToRight()
        if (numbers) Text((line.new ?: line.old)?.toString().orEmpty(), Modifier.width(44.dp).padding(end = 6.dp).clearAndSetSemantics {},
            color = palette.TextLo, textAlign = TextAlign.End, style = small, maxLines = 1)
        Text(if (line.kind == '-') "−" else line.kind.toString(), Modifier.padding(start = if (numbers) 0.dp else 10.dp).width(14.dp).clearAndSetSemantics {},
            color = if (tint == Color.Transparent) palette.TextLo else tint, style = small)
        Text(text, Modifier.weight(1f), style = small)
    } }
}

/** A short diff inside a card. Long ones scroll. */
@Composable
internal fun ShellyDiffBox(lines: List<CodeLine>, file: String, modifier: Modifier = Modifier, maxHeight: Dp = 260.dp) {
    val marks = remember(lines) { changeMarks(lines) }
    val syntax = remember(file) { Syntax.forFile(file.substringAfterLast('/')) }
    Column(modifier.fillMaxWidth().clip(ControlShape).background(ShellColors.Ink).heightIn(max = maxHeight)
        .verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        val numbered = lines.any { it.old != null || it.new != null }
        lines.take(400).forEachIndexed { index, line ->
            if (line.kind == '…') ShellyDiffGap(null) else ShellyDiffLine(line, marks[index], syntax, numbers = numbered)
        }
        if (lines.size > 400) Text("${lines.size - 400} more lines not shown", Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            color = ShellColors.Amber, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun ShellyDiffGap(hidden: Int?, expand: (() -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().background(ShellColors.Raised.copy(alpha = .6f))
        .then(if (expand != null) Modifier.clickable(onClickLabel = "Show the whole file", onClick = expand).heightIn(min = 40.dp) else Modifier)
        .padding(horizontal = 12.dp, vertical = 4.dp), contentAlignment = Alignment.CenterStart) {
        Text(if (hidden == null) "⋯" else "$hidden unmodified " + if (hidden == 1) "line" else "lines",
            color = ShellColors.TextLo, style = MaterialTheme.typography.labelMedium)
    }
}
