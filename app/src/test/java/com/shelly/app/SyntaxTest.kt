package com.shelly.app

import androidx.compose.ui.text.AnnotatedString
import com.shelly.app.ui.sftp.*
import com.shelly.app.ui.theme.AppAccent
import com.shelly.app.ui.theme.ShellPalette
import org.junit.Assert.*
import org.junit.Test

class SyntaxTest {
    private val palette = ShellPalette(true, AppAccent.Blue)

    @Test fun keysAndStringsKeepCommentCharacters() {
        val json = highlight("{\"url\": \"https://host/#part\", \"n\": 42}", Syntax.Json, palette)
        assertEquals(listOf(palette.Sky, palette.Online, palette.Sky, palette.Amber), json.spanStyles.map { it.item.color })
        assertEquals(Syntax.Config, Syntax.forFile(".env.local"))
        assertTrue(highlight("true #test", Syntax.forFile("memo.txt"), palette).spanStyles.isEmpty())
    }

    @Test fun blockStateWorksWithLazyRows() {
        val lines = listOf("/* comment", "still here", "*/ val x = 1", "val s = \"/*\"", "foo()")
        assertArrayEquals(booleanArrayOf(false, true, true, false, false), commentStarts(lines, Syntax.Code))
        assertEquals(palette.TextLo, highlight(lines[1], Syntax.Code, palette, true).spanStyles.single().item.color)
    }

    @Test fun gutterIncludesBlankAndTrailingLinesAndTabsRoundTrip() {
        val source = "\tpass\n\nfoo()\n"
        val shown = codeColors(palette, Syntax.Python).filter(AnnotatedString(source))
        assertEquals(source.replace("\t", "    "), shown.text.text)
        val starts = lineStarts(source)
        assertArrayEquals(intArrayOf(0, 6, 7, 13), starts)
        for (i in 0..source.length) {
            val offset = shown.offsetMapping.originalToTransformed(i)
            assertEquals(i, shown.offsetMapping.transformedToOriginal(offset))
            assertEquals(starts.lineIndex(i), lineStarts(shown.text.text).lineIndex(offset))
        }
    }

    @Test fun incrementalOffsetsMatchRebuildingAfterMixedEdits() {
        val random = kotlin.random.Random(7)
        var text = "a\n\nend\n"
        var offsets = lineStarts(text)
        repeat(1000) {
            val start = random.nextInt(text.length + 1)
            val end = random.nextInt(start, text.length + 1)
            val insert = listOf("", "a", "\n", "\tfoo\n", "x\n\ny", "🚀").random(random)
            text = text.replaceRange(start, end, insert)
            offsets = offsets.afterEdit(text, start, end - start, insert.length)
            assertArrayEquals(lineStarts(text), offsets)
        }
    }

    @Test fun selectionDoesNotWriteDraftAndShortLinesPromoteEditor() {
        val pos = PreviewPosition()
        var writes = 0
        pos.persist = { writes++ }
        val initial = androidx.compose.ui.text.input.TextFieldValue("a\n".repeat(199))
        pos.draft = initial
        assertFalse(pos.largeEditor)
        pos.draft = initial.copy(selection = androidx.compose.ui.text.TextRange(7))
        assertEquals(1, writes)
        pos.draft = androidx.compose.ui.text.input.TextFieldValue(initial.text + "\n")
        assertTrue(pos.largeEditor)
        pos.draft = null
        assertEquals(3, writes)
        assertFalse(pos.largeEditor)
    }
}
