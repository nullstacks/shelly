package com.shelly.app.ui.terminal

import com.shelly.app.ui.components.ShellMenu
import com.shelly.app.ui.components.ShellMenuItem
import com.shelly.app.ui.components.ShellIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.components.SearchField
import com.shelly.app.ui.theme.ControlShape
import com.shelly.app.ui.theme.Mono
import com.shelly.app.ui.theme.ShellColors

internal val TerminalControlHeight = 48.dp
/** Same limits as Settings → Terminal appearance. */
internal const val MinTerminalFont = 10f
internal const val MaxTerminalFont = 22f

@Composable
internal fun TerminalActions(
    connected: Boolean,
    hasSnippets: Boolean,
    shortcutsVisible: Boolean,
    imeVisible: Boolean,
    fontSize: Float,
    onFontSize: (Float) -> Unit,
    onPaste: () -> Unit,
    onFind:()->Unit, onLast:()->Unit,
    onSelect: () -> Unit,
    onFiles: () -> Unit,
    onSnippets: () -> Unit,
    hasHistory: Boolean,
    onHistory: () -> Unit,
    onToggleShortcuts: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onClose: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) { Icon(ShellIcons.MoreVert, "Terminal actions") }
        ShellMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Row(
                Modifier.padding(start = 12.dp, end = 4.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(ShellIcons.FormatSize, null, tint = ShellColors.TextLo)
                Text("Text size", Modifier.padding(start = 12.dp).weight(1f, fill = false).widthIn(min = 80.dp),
                    style = MaterialTheme.typography.bodyLarge)
                IconButton({ onFontSize((fontSize - 1).coerceAtLeast(MinTerminalFont)) }, enabled = fontSize > MinTerminalFont) {
                    Icon(ShellIcons.Remove, "Smaller text")
                }
                Text(fontSize.toInt().toString(), Modifier.widthIn(min = 22.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = Mono))
                IconButton({ onFontSize((fontSize + 1).coerceAtMost(MaxTerminalFont)) }, enabled = fontSize < MaxTerminalFont) {
                    Icon(ShellIcons.Add, "Larger text")
                }
            }
            HorizontalDivider(color = CardBorder)
            ShellMenuItem({ Text("Find output") }, { expanded = false; onFind() }, leadingIcon = { Icon(ShellIcons.Search, null) })
            ShellMenuItem({ Text("Select last output") }, { expanded = false; onLast() }, leadingIcon = { Icon(ShellIcons.Terminal, null) })
            ShellMenuItem(
                text = { Text("Select visible text") },
                leadingIcon = { Icon(ShellIcons.SelectAll, null) },
                onClick = { expanded = false; onSelect() },
            )
            ShellMenuItem(
                text = { Text("Paste from clipboard") },
                leadingIcon = { Icon(ShellIcons.ContentPaste, null) },
                enabled = connected,
                onClick = { expanded = false; onPaste() },
            )
            ShellMenuItem(
                text = { Text("Browse files") },
                leadingIcon = { Icon(ShellIcons.FolderOpen, null) },
                onClick = { expanded = false; onFiles() },
            )
            if (hasSnippets) {
                ShellMenuItem(
                    text = { Text("Run a snippet") },
                    leadingIcon = { Icon(ShellIcons.DataObject, null) },
                    enabled = connected,
                    onClick = { expanded = false; onSnippets() },
                )
            }
            if (hasHistory) {
                ShellMenuItem(
                    text = { Text("Run from history") },
                    leadingIcon = { Icon(ShellIcons.History, null) },
                    enabled = connected,
                    onClick = { expanded = false; onHistory() },
                )
            }
            ShellMenuItem(
                text = { Text(if (shortcutsVisible) "Hide shortcut keys" else "Show shortcut keys") },
                leadingIcon = { Icon(ShellIcons.MoreHoriz, null) },
                onClick = { expanded = false; onToggleShortcuts() },
            )
            if (!shortcutsVisible) {
                ShellMenuItem(
                    text = { Text(keyboardLabel(imeVisible)) },
                    leadingIcon = { Icon(keyboardIcon(imeVisible), null) },
                    onClick = { expanded = false; onToggleKeyboard() },
                )
            }
            HorizontalDivider(color = CardBorder)
            ShellMenuItem(
                text = { Text("Close session", color = ShellColors.Danger) },
                leadingIcon = { Icon(ShellIcons.Close, null, tint = ShellColors.Danger) },
                onClick = { expanded = false; onClose() },
            )
        }
    }
}

private val CommonKeys = listOf("Tab", "Ctrl", "←", "↑", "↓", "→")
private val ExtraKeyRows = (1..12).map{"F$it"}.chunked(4) + listOf(
    listOf("Esc", "Alt", "Home", "End"),
    listOf("PgUp", "PgDn", "|", "~"),
    listOf("/", "-", "_", "\\"),
)

@Composable
internal fun TerminalKeyBar(selected: String, imeVisible: Boolean, onKeyboard: () -> Unit, onKey: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    HorizontalDivider(color = CardBorder)
    Row(Modifier.fillMaxWidth().heightIn(min = TerminalControlHeight).background(ShellColors.Surface),
        verticalAlignment = Alignment.CenterVertically) {
        Box {
            IconButton(onClick = { expanded = true }) {
                if (selected == "Alt") {
                    Text("Alt", Modifier.semantics { contentDescription = "More keys, Alt armed" }, color = ShellColors.Accent,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono))
                } else {
                    Icon(ShellIcons.MoreHoriz, "More keys", tint = ShellColors.TextLo)
                }
            }
            ShellMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                Column(Modifier.padding(horizontal = 6.dp)) {
                    ExtraKeyRows.forEach { keys ->
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            keys.forEach { label ->
                                TerminalKey(label, label == selected) { expanded = false; onKey(label) }
                            }
                        }
                    }
                }
            }
        }
        val quickKeys=remember{runCatching { com.shelly.app.data.storage.note("keys") }.getOrDefault("").split(" ").filter { it in CommonKeys || it in ExtraKeyRows.flatten() }.ifEmpty{CommonKeys}}
        LazyRow(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            items(quickKeys) { label -> TerminalKey(label, label == selected) { onKey(label) } }
        }
        IconButton(onClick = onKeyboard) { Icon(keyboardIcon(imeVisible), keyboardLabel(imeVisible), tint = ShellColors.Accent) }
    }
}

@Composable
private fun TerminalKey(label: String, selected: Boolean, onClick: () -> Unit) {
    val description = when (label) {
        "←" -> "Left arrow"
        "↑" -> "Up arrow"
        "↓" -> "Down arrow"
        "→" -> "Right arrow"
        "PgUp" -> "Page up"
        "PgDn" -> "Page down"
        else -> label
    }
    val action = if (label == "Ctrl" || label == "Alt") {
        Modifier.toggleable(selected, role = Role.Switch, onValueChange = { onClick() })
    } else {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    }
    Box(
        Modifier.sizeIn(minWidth = 48.dp, minHeight = TerminalControlHeight).then(action)
            .semantics { contentDescription = description }.padding(horizontal = 2.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (selected) ShellColors.Ink else ShellColors.TextHi
        val key = Modifier.widthIn(min = 40.dp).clip(ControlShape)
            .background(if (selected) ShellColors.Accent else ShellColors.Raised)
            .padding(horizontal = 6.dp, vertical = 8.dp)
        val rotation = when (label) {
            "←" -> -90f
            "↑" -> 0f
            "↓" -> 180f
            "→" -> 90f
            else -> null
        }
        if (rotation != null) {
            Box(key, contentAlignment = Alignment.Center) {
                Icon(ShellIcons.ArrowUpward, null, Modifier.size(18.dp).rotate(rotation), tint)
            }
        } else {
            Text(label, key, color = tint, style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono),
                textAlign = TextAlign.Center)
        }
    }
}

private fun keyboardIcon(visible: Boolean) = if (visible) ShellIcons.KeyboardHide else ShellIcons.Keyboard
private fun keyboardLabel(visible: Boolean) = if (visible) "Hide keyboard" else "Show keyboard"

@Composable
internal fun <T> TerminalPicker(
    title: String,
    searchLabel: String,
    entries: List<T>,
    entryKey: (T) -> String,
    entryTitle: (T) -> String,
    entryDetail: (T) -> String,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
    sorted: Boolean = true,
    monospaceTitle: Boolean = false,
    emptyText: String = "No matches",
) {
    var query by rememberSaveable { mutableStateOf("") }
    val ordered = remember(entries, sorted) { if (sorted) entries.sortedBy { entryTitle(it).lowercase() } else entries }
    val results = remember(ordered, query) {
        val term = query.trim()
        ordered.filter { entryTitle(it).contains(term, ignoreCase = true) || entryDetail(it).contains(term, ignoreCase = true) }
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                color = ShellColors.Surface,
                shape = com.shelly.app.ui.theme.CardShape
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), style=MaterialTheme.typography.titleLarge)
                        IconButton(onDismiss) { Icon(ShellIcons.Close, "Close picker") }
                    }
                SearchField(query, { query = it }, searchLabel)
                if (results.isEmpty()) {
                    Text(if (entries.isEmpty()) emptyText else "No matches", style = MaterialTheme.typography.bodyMedium,
                        color = ShellColors.TextLo, modifier = Modifier.padding(8.dp))
                } else {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        items(results, key = entryKey) { entry ->
                            Column(Modifier.fillMaxWidth().clip(ControlShape)
                                .clickable(role = Role.Button) { onSelect(entry) }
                                .heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Text(entryTitle(entry),
                                    style = if (monospaceTitle) MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono)
                                        else MaterialTheme.typography.titleMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(entryDetail(entry), color = ShellColors.TextLo,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
internal fun TerminalTextPreview(text: String, note: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium)
        Text(text, Modifier.fillMaxWidth().heightIn(max = 200.dp).clip(ControlShape)
            .background(ShellColors.Ink).verticalScroll(rememberScrollState()).padding(10.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), color = ShellColors.TextHi)
    }
}
