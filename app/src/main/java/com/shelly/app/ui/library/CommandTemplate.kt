package com.shelly.app.ui.library

import com.shelly.app.data.quote

// ICU on Android rejects unmatched closing braces even where the desktop JVM accepts them.
internal val variable = Regex("""\{\{([a-zA-Z_][a-zA-Z_0-9]*)(?::([^{}]+))?\}\}""")

internal fun resolve(command: String, values: Map<String, String>): String {
    val resolved =
        variable.replace(command) { match ->
            val key = match.groupValues[1]
            val type = match.groupValues[2]
            val value = values[key].orEmpty()
            require(value.isNotBlank() && value.none { it.isISOControl() }) { "Enter $key" }
            when (type) {
                "number" -> require(value.toLongOrNull() != null) { "Enter a whole number" }
                "path" -> require(value.startsWith("/")) { "Use an absolute path" }
                "",
                "text" -> Unit
                else -> require(value in type.split("|")) { "Choose $key" }
            }
            // A shell-quoted value is only safe outside quoting and command substitutions.
            val prefix = command.take(match.range.first)
            var quoted: Char? = null
            var escaped = false
            for (c in prefix) {
                when {
                    escaped -> escaped = false
                    c == '\\' && quoted != '\'' -> escaped = true
                    quoted == c -> quoted = null
                    quoted == null && c in "'\"" -> quoted = c
                }
            }
            require(quoted == null && !escaped && '`' !in prefix && !prefix.contains("$(")) {
                "Keep parameters outside quotes and command substitutions"
            }
            val before = prefix.lastOrNull()
            val after = command.drop(match.range.last + 1).firstOrNull()
            require(
                (before == null || before.isWhitespace()) && (after == null || after.isWhitespace())
            ) {
                "Use standalone placeholders outside quotes"
            }
            quote(value)
        }
    require(resolved.isNotBlank() && !resolved.contains("{{")) { "Check command template" }
    return resolved
}
