package com.shelly.app.ui.ai

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

internal enum class Mark { Good, Warning, Bad, Info, Done, Open }

/** What a reply can be made of. Everything is drawn locally from plain text; nothing in it can run or open anything. */
internal sealed interface Part {
    data class Heading(val text: String, val level: Int) : Part
    data class Paragraph(val text: String) : Part
    data class Item(val text: String, val depth: Int, val number: String? = null, val mark: Mark? = null) : Part
    data class Callout(val text: String, val title: String?, val mark: Mark?) : Part
    data class Table(val header: List<String>, val rows: List<List<String>>) : Part
    data object Rule : Part
}

private val headingLine = Regex("""^(#{1,6})\s+(.+?)\s*#*$""")
private val itemLine = Regex("""^(\s*)(?:[-*+•]|(\d{1,3})[.)])\s+(.*)$""")
private val taskText = Regex("""^\[([ xX])]\s+(.*)$""")
private val ruleLine = Regex("""^\s*([-*_])(?:\s*\1){2,}\s*$""")
private val dividerCell = Regex("""^:?-{1,}:?$""")
private val calloutTitle = Regex("""^\[!(\w+)]\s*(.*)$""")
private val cellBreak = Regex("""(?<!\\)\|""")
private val marks = listOf("✅" to Mark.Good, "✔️" to Mark.Good, "✔" to Mark.Good, "🟢" to Mark.Good, "⚠️" to Mark.Warning, "⚠" to Mark.Warning,
    "🟡" to Mark.Warning, "🟠" to Mark.Warning, "❌" to Mark.Bad, "🔴" to Mark.Bad, "🚨" to Mark.Bad, "ℹ️" to Mark.Info, "ℹ" to Mark.Info)

/** Splits a leading status symbol from its text, also when it's inside bold: `**✅ Disk**`. */
internal fun marked(text: String): Pair<Mark?, String> {
    val bold = if (text.startsWith("**")) "**" else ""
    val body = text.drop(bold.length)
    val (symbol, mark) = marks.firstOrNull { body.startsWith(it.first) } ?: return null to text
    return mark to bold + body.drop(symbol.length).trimStart(' ', ':', '-', '\uFE0F')
}

private fun cells(line: String) = line.trim().removePrefix("|").removeSuffix("|").split(cellBreak).map { it.trim().replace("\\|", "|") }

internal fun answerParts(text: String): List<Part> = buildList {
    val lines = text.lines()
    val paragraph = mutableListOf<String>()
    fun flush() {
        if (paragraph.isNotEmpty()) add(Part.Paragraph(paragraph.joinToString("\n") { it.trim() }))
        paragraph.clear()
    }
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val heading = headingLine.find(line.trimStart())
        val item = itemLine.find(line)
        when {
            line.isBlank() -> flush()
            '|' in line && i + 1 < lines.size && '|' in lines[i + 1] && cells(lines[i + 1]).all { dividerCell.matches(it) } -> {
                flush()
                val header = cells(line)
                val rows = mutableListOf<List<String>>()
                i += 2
                while (i < lines.size && '|' in lines[i]) {
                    val row = cells(lines[i++])
                    rows += List(header.size) { row.getOrElse(it) { "" } }
                }
                add(Part.Table(header, rows))
                continue
            }
            heading != null -> { flush(); add(Part.Heading(heading.groupValues[2], heading.groupValues[1].length)) }
            ruleLine.matches(line) -> { flush(); add(Part.Rule) }
            line.trimStart().startsWith(">") -> {
                flush()
                val quoted = mutableListOf<String>()
                while (i < lines.size && lines[i].trimStart().startsWith(">")) quoted += lines[i++].trimStart().drop(1).trim()
                val title = calloutTitle.find(quoted.first())
                val kind = when (title?.groupValues?.get(1)?.uppercase()) {
                    "NOTE", "INFO", "IMPORTANT" -> "Note" to Mark.Info
                    "TIP", "SUCCESS" -> "Tip" to Mark.Good
                    "WARNING" -> "Warning" to Mark.Warning
                    "CAUTION", "DANGER", "ERROR" -> "Caution" to Mark.Bad
                    else -> null
                }
                if (kind != null) add(Part.Callout((listOf(title!!.groupValues[2]) + quoted.drop(1)).joinToString("\n").trim(), kind.first, kind.second))
                else marked(quoted.joinToString("\n").trim()).let { (mark, body) -> add(Part.Callout(body, null, mark)) }
                continue
            }
            item != null -> {
                flush()
                val (indent, number, body) = item.destructured
                val task = taskText.find(body)
                val (mark, rest) = if (task != null) (if (task.groupValues[1] == " ") Mark.Open else Mark.Done) to task.groupValues[2] else marked(body)
                add(Part.Item(rest, (indent.replace("\t", "  ").length / 2).coerceAtMost(2), number.ifEmpty { null }, mark))
            }
            // A line that starts with a status symbol is a status row even without a bullet.
            marked(line.trim()).first != null -> { flush(); marked(line.trim()).let { (mark, body) -> add(Part.Item(body, 0, null, mark)) } }
            line.startsWith("  ") && paragraph.isEmpty() && lastOrNull() is Part.Item ->
                add((removeAt(lastIndex) as Part.Item).let { it.copy(text = it.text + "\n" + line.trim()) })
            else -> paragraph += line
        }
        i++
    }
    flush()
}

private val inline = Regex("""`([^`\n]+)`|\*\*(.+?)\*\*|__(.+?)__|~~(.+?)~~|(?<![\w*])\*([^*\s](?:[^*\n]*[^*\s])?)\*(?![\w*])|!?\[([^\]\n]+)]\((\S+?)\)""")

/** Links are shown with their address and can't be tapped, since a reply may repeat text from an untrusted log. */
internal fun inlineText(text: String, accent: Color, code: Color): AnnotatedString = buildAnnotatedString {
    fun write(source: String) {
        var start = 0
        for (token in inline.findAll(source)) {
            append(source.substring(start, token.range.first))
            val group = (1..6).first { token.groups[it] != null }
            val body = token.groupValues[group]
            when (group) {
                1 -> withStyle(SpanStyle(color = accent, background = code, fontFamily = Mono, fontSize = androidx.compose.ui.unit.TextUnit(.92f, androidx.compose.ui.unit.TextUnitType.Em))) { append(body) }
                2, 3 -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { write(body) }
                4 -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { write(body) }
                5 -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { write(body) }
                else -> { write(body); token.groupValues[7].let { if (it != body) append(" ($it)") } }
            }
            start = token.range.last + 1
        }
        append(source.substring(start))
    }
    write(text)
}

private val Mark.icon: ImageVector get() = when (this) {
    Mark.Good, Mark.Done -> ShellIcons.CheckCircle
    Mark.Warning -> ShellIcons.Warning
    Mark.Bad -> ShellIcons.Error
    Mark.Info -> ShellIcons.Info
    Mark.Open -> ShellIcons.PauseCircle
}
private val Mark.spoken get() = when (this) {
    Mark.Good -> "OK"; Mark.Warning -> "Warning"; Mark.Bad -> "Problem"; Mark.Info -> "Note"; Mark.Done -> "Done"; Mark.Open -> "Not done"
}
@Composable private fun Mark.tint() = when (this) {
    Mark.Good, Mark.Done -> ShellColors.Online
    Mark.Warning -> ShellColors.Amber
    Mark.Bad -> ShellColors.Danger
    Mark.Info -> ShellColors.Accent
    Mark.Open -> ShellColors.TextLo
}

@Composable
private fun Rich(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyLarge, color: Color = ShellColors.TextHi) {
    val accent = ShellColors.Accent
    val code = ShellColors.AccentSurface
    Text(remember(text, accent, code) { inlineText(text, accent, code) }, modifier, style = style, color = color)
}

@Composable
internal fun AnswerProse(text: String) {
    val parts = remember(text) { answerParts(text) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        var at = 0
        while (at < parts.size) {
            val part = parts[at]
            // Several status rows in a row read best as one card.
            if (part is Part.Item && part.mark != null && part.depth == 0) {
                val end = (at until parts.size).firstOrNull { parts[it].let { next -> next !is Part.Item || next.mark == null || next.depth > 0 } } ?: parts.size
                if (end - at > 1) {
                    StatusCard(parts.subList(at, end).filterIsInstance<Part.Item>())
                    at = end
                    continue
                }
            }
            when (part) {
                is Part.Heading -> Rich(part.text, Modifier.padding(top = if (at == 0) 0.dp else 6.dp).semantics { heading() },
                    if (part.level <= 2) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall)
                is Part.Paragraph -> Rich(part.text)
                is Part.Item -> ItemRow(part)
                is Part.Callout -> CalloutBox(part)
                is Part.Table -> TableCard(part)
                Part.Rule -> HorizontalDivider(color = CardBorder)
            }
            at++
        }
    }
}

@Composable
private fun ItemRow(item: Part.Item) {
    Row(Modifier.fillMaxWidth().padding(start = (item.depth * 18).dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            item.mark != null -> ShellIcon(item.mark.icon, item.mark.spoken, Modifier.padding(top = 2.dp).size(20.dp), item.mark.tint())
            item.number != null -> Text(item.number + ".", Modifier.widthIn(min = 20.dp), color = ShellColors.Accent,
                fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
            else -> Text(if (item.depth == 0) "•" else "◦", Modifier.widthIn(min = 12.dp).clearAndSetSemantics {}, color = ShellColors.Accent,
                style = MaterialTheme.typography.bodyLarge)
        }
        Rich(item.text, Modifier.weight(1f))
    }
}

@Composable
private fun StatusCard(items: List<Part.Item>) {
    SurfaceCard {
        items.forEachIndexed { index, item ->
            if (index > 0) GroupDivider(CardInset + 20.dp + ItemGap)
            Row(Modifier.fillMaxWidth().padding(horizontal = CardInset, vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                ShellIcon(item.mark!!.icon, item.mark.spoken, Modifier.padding(top = 1.dp).size(20.dp), item.mark.tint())
                Rich(item.text, Modifier.weight(1f), MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun CalloutBox(part: Part.Callout) {
    val tint = part.mark?.tint() ?: ShellColors.TextLo
    Row(Modifier.fillMaxWidth().clip(ControlShape).background(tint.copy(alpha = .12f)).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (part.mark != null) ShellIcon(part.mark.icon, if (part.title == null) part.mark.spoken else null, Modifier.size(20.dp), tint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (part.title != null) Text(part.title, color = tint, style = MaterialTheme.typography.labelLarge)
            if (part.text.isNotEmpty()) Rich(part.text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private val percent = Regex("""^~?(\d{1,3}(?:\.\d+)?)\s?%$""")

/** Two columns become label and value rows. Wider tables scroll sideways so words are never crushed. */
@Composable
private fun TableCard(table: Part.Table) {
    val pairs = table.header.size == 2
    SurfaceCard {
        if (pairs) {
            if (table.header.any { it.isNotEmpty() }) Row(Modifier.fillMaxWidth().padding(horizontal = CardInset, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                for ((index, title) in table.header.withIndex()) Rich(title, Modifier.weight(if (index == 0) .42f else .58f), MaterialTheme.typography.labelMedium, ShellColors.TextLo)
            }
            for (row in table.rows) {
                HorizontalDivider(color = CardBorder)
                Row(Modifier.fillMaxWidth().padding(horizontal = CardInset, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                    Cell(row[0], Modifier.weight(.42f), ShellColors.TextLo)
                    Cell(row[1], Modifier.weight(.58f), ShellColors.TextHi)
                }
            }
        } else BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
            // Give each column room for its longest entry, within reason.
            val widths = table.header.indices.map { column ->
                val longest = (table.rows.map { it[column] } + table.header[column]).maxOf { it.length }
                (longest * 8 * scale).dp.coerceIn(64.dp, 190.dp) + 24.dp
            }
            val total = widths.fold(0.dp) { sum, width -> sum + width }
            val spare = ((maxWidth - total) / widths.size).coerceAtLeast(0.dp)
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                Row(Modifier.background(ShellColors.AccentSurface.copy(alpha = .5f))) {
                    table.header.forEachIndexed { column, title ->
                        Rich(title, Modifier.width(widths[column] + spare).padding(horizontal = 12.dp, vertical = 9.dp), MaterialTheme.typography.labelMedium, ShellColors.TextLo)
                    }
                }
                table.rows.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider(Modifier.width(total + spare * widths.size), color = CardBorder)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        row.forEachIndexed { column, cell -> Cell(cell, Modifier.width(widths[column] + spare).padding(horizontal = 12.dp, vertical = 10.dp), ShellColors.TextHi) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Cell(text: String, modifier: Modifier, color: Color) {
    val (mark, body) = remember(text) { marked(text) }
    val share = percent.find(body)?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it <= 100 }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (mark != null) ShellIcon(mark.icon, mark.spoken, Modifier.padding(top = 1.dp).size(18.dp), mark.tint())
            Rich(body, style = MaterialTheme.typography.bodyMedium, color = color)
        }
        if (share != null) Box(Modifier.fillMaxWidth().height(4.dp).clip(androidx.compose.foundation.shape.CircleShape).background(ShellColors.Outline)) {
            Box(Modifier.fillMaxWidth(share / 100f).fillMaxHeight().background(mark?.tint() ?: ShellColors.Accent))
        }
    }
}
