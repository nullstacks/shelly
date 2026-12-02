package com.shelly.app.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

@Composable
internal fun TerminalActions(
    connected: Boolean,
    hasSnippets: Boolean,
    shortcutsVisible: Boolean,
    imeVisible: Boolean,
    onPaste: () -> Unit,
    onSnippets: () -> Unit,
    onToggleShortcuts: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onClose: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) { Icon(Icons.Rounded.MoreVert, "Terminal actions") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Paste from clipboard") },
                leadingIcon = { Icon(Icons.Rounded.ContentPaste, null) },
                enabled = connected,
                onClick = { expanded = false; onPaste() },
            )
            if (hasSnippets) {
                DropdownMenuItem(
                    text = { Text("Run a snippet") },
                    leadingIcon = { Icon(Icons.Rounded.DataObject, null) },
                    enabled = connected,
                    onClick = { expanded = false; onSnippets() },
                )
            }
            DropdownMenuItem(
                text = { Text(if (shortcutsVisible) "Hide shortcut keys" else "Show shortcut keys") },
                leadingIcon = { Icon(Icons.Rounded.MoreHoriz, null) },
                onClick = { expanded = false; onToggleShortcuts() },
            )
            if (!shortcutsVisible) {
                DropdownMenuItem(
                    text = { Text(keyboardLabel(imeVisible)) },
                    leadingIcon = { Icon(keyboardIcon(imeVisible), null) },
                    onClick = { expanded = false; onToggleKeyboard() },
                )
            }
            HorizontalDivider(color = CardBorder)
            DropdownMenuItem(
                text = { Text("Close session", color = ShellColors.Danger) },
                leadingIcon = { Icon(Icons.Rounded.Close, null, tint = ShellColors.Danger) },
                onClick = { expanded = false; onClose() },
            )
        }
    }
}

private val CommonKeys = listOf("Tab", "Ctrl", "←", "↑", "↓", "→")
private val ExtraKeyRows = listOf(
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
                    Icon(Icons.Rounded.MoreHoriz, "More keys", tint = ShellColors.TextLo)
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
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
        LazyRow(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            items(CommonKeys) { label -> TerminalKey(label, label == selected) { onKey(label) } }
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
        Text(
            label, Modifier.widthIn(min = 40.dp).clip(ControlShape)
                .background(if (selected) ShellColors.Accent else ShellColors.Raised)
                .padding(horizontal = 6.dp, vertical = 9.dp),
            color = if (selected) ShellColors.Ink else ShellColors.TextHi,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono), textAlign = TextAlign.Center,
        )
    }
}

private fun keyboardIcon(visible: Boolean) = if (visible) Icons.Rounded.KeyboardHide else Icons.Rounded.Keyboard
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
) {
    var query by rememberSaveable { mutableStateOf("") }
    val sorted = remember(entries) { entries.sortedBy { entryTitle(it).lowercase() } }
    val results = remember(sorted, query) {
        val term = query.trim()
        sorted.filter { entryTitle(it).contains(term, ignoreCase = true) || entryDetail(it).contains(term, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchField(query, { query = it }, searchLabel)
                if (results.isEmpty()) {
                    Text("No matches", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
                } else {
                    LazyColumn(Modifier.heightIn(max = 240.dp)) {
                        items(results, key = entryKey) { entry ->
                            Column(Modifier.fillMaxWidth().clip(ControlShape)
                                .clickable(role = Role.Button) { onSelect(entry) }
                                .heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Text(entryTitle(entry), style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(entryDetail(entry), color = ShellColors.TextLo,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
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
