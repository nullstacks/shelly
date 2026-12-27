package com.shelly.app

import androidx.compose.ui.graphics.Color
import com.shelly.app.ui.ai.*
import org.junit.Assert.*
import org.junit.Test

class AnswerPartsTest {
    private fun plain(text: String) = inlineText(text, Color.Blue, Color.Gray).text

    @Test fun readsTheFormattingModelsUse() {
        assertEquals(listOf(
            Part.Heading("Result", 2), Part.Paragraph("All good.\nReally."),
            Part.Item("**Disk** 39%", 0, null, Mark.Good), Part.Item("**Swap** high", 0, null, Mark.Warning), Part.Item("**nginx** down", 0, null, Mark.Bad),
            Part.Item("First\nmore", 0, "1"), Part.Item("inner", 1), Part.Item("todo", 0, null, Mark.Open), Part.Item("done", 0, null, Mark.Done), Part.Rule,
            Part.Callout("This deletes data.\nBack up first.", "Warning", Mark.Warning), Part.Callout("plain quote", null, null)),
            answerParts("""## Result
All good.
Really.
- ✅ **Disk** 39%
⚠️ **Swap** high
* **❌ nginx** down
1. First
   more
  - inner
- [ ] todo
- [x] done
---
> [!WARNING]
> This deletes data.
> Back up first.

> plain quote"""))
    }

    @Test fun readsTablesIncludingUnevenAndUnfinishedOnes() {
        assertEquals(listOf(Part.Table(listOf("Name", "Use"), listOf(listOf("root", "39%"), listOf("a|b", ""))), Part.Paragraph("After")),
            answerParts("| Name | Use |\n|:--|--:|\n| root | 39% | extra |\n| a\\|b |\nAfter"))
        // While a reply streams in, the header arrives before the line that makes it a table.
        assertEquals(listOf(Part.Paragraph("| Name | Use |")), answerParts("| Name | Use |"))
        assertEquals(listOf(Part.Table(listOf("A", "B"), emptyList())), answerParts("A | B\n--- | ---"))
        assertEquals(listOf(Part.Paragraph("ps aux | grep x\nls | wc")), answerParts("ps aux | grep x\nls | wc"))
    }

    @Test fun inlineTextKeepsCommandsAndShowsWhereLinksGo() {
        assertEquals("use ls *.log and rm bold code", plain("use `ls *.log` and **rm `bold` code**"))
        assertEquals("2 * 3 * 4 and *.txt *.md", plain("2 * 3 * 4 and *.txt *.md"))
        assertEquals("snake_case_name and __init", plain("snake_case_name and __init"))
        assertEquals("docs (https://x.test/a) https://y.test", plain("[docs](https://x.test/a) [https://y.test](https://y.test)"))
        assertEquals("open **unfinished", plain("open **unfinished"))
        assertEquals(null to "✨ new", marked("✨ new"))
    }

    @Test fun oddInputNeverFails() {
        for (text in listOf("", "|", "|\n|", "> ", ">", "# ", "#nospace", "-", "- ", "1.", "***", "`", "| |\n|-|", "✅", "**✅**", "> [!NOPE]")) answerParts(text).forEach { plain(it.toString()) }
        assertEquals(listOf(Part.Paragraph("#nospace")), answerParts("#nospace"))
    }
}
