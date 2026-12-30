package com.shelly.app.ui.agents

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*

private val localReference = Regex("""(?<!!)\[[^\]\n]{1,200}]\(<?([^\n)>]{1,1024})>?\)|`([^`\n]{1,1024})`""")
private val extension = Regex("""\.[a-zA-Z0-9]{1,12}$""")

/** Links are inert until tapped. Display the actual path, never a link's untrusted caption. */
internal fun replyFiles(text: String, folder: String): List<String> {
    if (!folder.startsWith('/') || ('`' !in text && "](" !in text)) return emptyList()
    val root = folder.trimEnd('/') + "/"
    val paths = linkedSetOf<String>()
    var fence: String? = null
    for (line in text.lineSequence()) {
        val prefix = line.trimStart().take(3)
        if (prefix == "```" || prefix == "~~~") {
            if (fence == null) fence = prefix else if (prefix == fence) fence = null
            continue
        }
        if (fence != null) continue
        for (match in localReference.findAll(line)) {
            val link = match.groups[1]?.value
            val name = (link ?: match.groupValues[2]).removePrefix("./").substringBefore('#')
                .replace("%20", " ")
            if (name.startsWith("//") || name.startsWith('~') || name.startsWith('-') ||
                name.any { it.isISOControl() || it in ":?*|<>\\$" || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' } ||
                !extension.containsMatchIn(name) || (link == null && name.any { it.isWhitespace() })) continue
            val path = if (name.startsWith('/')) name else root + name
            if (!path.startsWith(root) || path.removePrefix(root).split('/').any { it == ".." || it == "." || it.isBlank() }) continue
            paths.add(path)
            if (paths.size == 6) return paths.toList()
        }
    }
    return paths.toList()
}

@Composable
internal fun ReplyFiles(text: String, folder: String, open: (String) -> Unit) {
    val files = remember(text, folder) { replyFiles(text, folder) }
    if (files.isEmpty()) return
    SurfaceCard {
        files.forEachIndexed { index, path ->
            if (index > 0) GroupDivider()
            ShellyListRow(path.substringAfterLast('/'), path, Modifier.clickable(onClickLabel = "Preview file") { open(path) },
                leading = { ShellIcon(ShellIcons.Description, null, Modifier.size(20.dp), ShellColors.Accent) })
        }
    }
}
