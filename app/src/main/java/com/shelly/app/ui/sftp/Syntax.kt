package com.shelly.app.ui.sftp

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.shelly.app.ui.theme.ShellPalette

internal enum class Syntax(val label: String, val comment: String = "", val block: String = "", val end: String = "") {
    Plain("Text"), Python("Python", "#"), Shell("Shell", "#"), Config("Config", "#"),
    Json("JSON"), Code("Code", "//", "/*", "*/"), Sql("SQL", "--", "/*", "*/"),
    Markup("Markup", "", "<!--", "-->");

    companion object {
        fun forFile(name: String): Syntax {
            val lower = name.lowercase()
            if (lower.startsWith(".env.") || lower.startsWith("dockerfile.")) return Config
            return when (lower.substringAfterLast('.')) {
                "py", "pyw", "pyi" -> Python
                "sh", "zsh", "bash", "bashrc", "profile", "zshrc", "fish", "bash_profile" -> Shell
                "ini", "yaml", "yml", "conf", "config", "properties", "toml", "env", "service",
                "dockerfile", "makefile", "cfg", "ssh_config", "sshd_config" -> Config
                "json", "jsonl", "ipynb" -> Json
                "sql" -> Sql
                "html", "htm", "xml", "svg", "xhtml" -> Markup
                "c", "cpp", "cc", "cs", "h", "hpp", "go", "rs", "php", "swift", "css", "scss",
                "java", "kt", "kts", "js", "ts", "jsx", "tsx", "mjs", "jsonc", "dart", "gradle" -> Code
                else -> Plain
            }
        }
    }
}

private val keywords = ("def fun class function return const let var val import from if elif then fi else sudo echo " +
    "server location listen proxy_pass for do done in as of while case esac export local async await yield break " +
    "continue try catch except raise finally throw pass not is and or with lambda new void int string bool public " +
    "private static package interface object when override data enum func fn use struct match switch include " +
    "select insert update delete into values where join on group order by limit create table drop set distinct").split(' ').toSet()
private val literals = setOf("true", "false", "null", "None", "True", "False", "nil", "undefined")

// Scan one logical line. Carry block comments between lines without parsing remote text as markup.
private inline fun scan(s: String, mode: Syntax, continued: Boolean, palette: ShellPalette?,
                        paint: (SpanStyle, Int, Int) -> Unit): Boolean {
    if (mode == Syntax.Plain) return false
    var block = continued
    var i = 0
    while (i < s.length) {
        val start = i
        val c = s[i]
        val color = when {
            block || (mode.block.isNotEmpty() && s.startsWith(mode.block, i)) -> {
                val end = s.indexOf(mode.end, if (block) i else i + mode.block.length)
                block = end < 0
                i = if (block) s.length else end + mode.end.length
                palette?.TextLo
            }
            mode.comment.isNotEmpty() && s.startsWith(mode.comment, i) -> {
                i = s.length
                palette?.TextLo
            }
            c == '"' || c == '\'' || c == '`' -> {
                i++
                while (i < s.length) {
                    val ch = s[i++]
                    if (ch == c) break
                    if (ch == '\\' && i < s.length) i++
                }
                var after = i
                while (s.getOrNull(after) == ' ') after++
                if (s.getOrNull(after) == ':') palette?.Sky else palette?.Online
            }
            c.isDigit() -> {
                i++
                while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == '_')) i++
                palette?.Amber
            }
            c.isLetter() || c == '_' || c == '$' -> {
                i++
                while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_' ||
                        (mode == Syntax.Config && s[i] in ".-"))) i++
                if (palette == null) continue
                val token = s.substring(start, i)
                val word = if (mode == Syntax.Sql) token.lowercase() else token
                var after = i
                while (s.getOrNull(after) == ' ') after++
                when {
                    word in literals -> palette.Amber
                    word in keywords -> palette.Lilac
                    mode == Syntax.Markup && start > 0 && s[start - 1] in "</" -> palette.Lilac
                    s.getOrNull(after) == '(' || c == '$' -> palette.Sky
                    mode == Syntax.Config && (s.getOrNull(after) == ':' || s.getOrNull(after) == '=') -> palette.Sky
                    else -> null
                }
            }
            else -> { i++; continue }
        }
        if (color != null) paint(SpanStyle(color = color), start, i)
    }
    return block
}

internal fun commentStarts(lines: List<String>, syntax: Syntax): BooleanArray? {
    if (syntax.block.isEmpty()) return null
    var block = false
    return BooleanArray(lines.size) { index ->
        val initial = block
        block = scan(lines[index], syntax, block, null) { _, _, _ -> }
        initial
    }
}

internal fun highlight(source: String, syntax: Syntax, palette: ShellPalette, initialBlock: Boolean = false): AnnotatedString {
    // Bound span creation for minified files and large drafts. Preview calls this per visible line.
    if (syntax == Syntax.Plain || source.length > 256 * 1024) return AnnotatedString(source)
    return buildAnnotatedString {
        append(source)
        var offset = 0
        var block = initialBlock
        var remaining = 6000
        for (line in source.lineSequence()) {
            block = scan(line, syntax, block, palette) { style, start, end ->
                addStyle(style, offset + start, offset + end)
                if (--remaining == 0) return@buildAnnotatedString
            }
            offset += line.length + 1
        }
    }
}

internal fun codeColors(palette: ShellPalette, syntax: Syntax) = VisualTransformation { input ->
    val shown = TabsAsSpaces.filter(input)
    TransformedText(highlight(shown.text.text, syntax, palette), shown.offsetMapping)
}

internal fun nextBlockState(line: String, syntax: Syntax, block: Boolean): Boolean =
    scan(line, syntax, block, null) { _, _, _ -> }
