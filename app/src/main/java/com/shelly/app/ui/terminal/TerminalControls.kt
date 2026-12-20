package com.shelly.app.ui.terminal

import com.shelly.app.ui.components.ShellIcon
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.*
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.components.SearchField
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.components.ShellMenu
import com.shelly.app.ui.components.ShellMenuItem
import com.shelly.app.ui.theme.ControlShape
import com.shelly.app.ui.theme.Mono
import com.shelly.app.ui.theme.ShellColors

internal val TerminalControlHeight = 48.dp
private val ShortcutKeyMinHeight = 40.dp
private val ShortcutRowGap = 2.dp
@Composable
internal fun TerminalActions(
    connected: Boolean,
    hasSnippets: Boolean,
    shortcutsVisible: Boolean,
    imeVisible: Boolean,
    fontSize: Float,
    onFontSize: (Float) -> Unit,
    onPaste: () -> Unit,
    onFind: () -> Unit,
    onLast: () -> Unit,
    onSelect: () -> Unit,
    onSnippets: () -> Unit,
    hasHistory: Boolean,
    onHistory: () -> Unit,
    onToggleShortcuts: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onClose: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        DockIcon(ShellIcons.MoreVert, "Terminal actions", { expanded = true })
        ShellMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Row(
                Modifier.padding(start = 12.dp, end = 4.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShellIcon(ShellIcons.FormatSize, null, tint = ShellColors.TextLo)
                Text(
                    "Text size",
                    Modifier.padding(start = 12.dp).weight(1f, fill = false).widthIn(min = 80.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
                IconButton(
                    { onFontSize((fontSize - 1).coerceAtLeast(MinTerminalFont)) },
                    enabled = fontSize > MinTerminalFont,
                ) {
                    ShellIcon(ShellIcons.Remove, "Smaller text")
                }
                Text(
                    fontSize.toInt().toString(),
                    Modifier.widthIn(min = 22.dp).testTag("terminal-menu-text-size"),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = Mono),
                )
                IconButton(
                    { onFontSize((fontSize + 1).coerceAtMost(MaxTerminalFont)) },
                    enabled = fontSize < MaxTerminalFont,
                ) {
                    ShellIcon(ShellIcons.Add, "Larger text")
                }
            }
            HorizontalDivider(color = CardBorder)
            ShellMenuItem(
                { Text("Find output") },
                {
                    expanded = false
                    onFind()
                },
                leadingIcon = { ShellIcon(ShellIcons.Search, null) },
            )
            ShellMenuItem(
                { Text("Select last output") },
                {
                    expanded = false
                    onLast()
                },
                leadingIcon = { ShellIcon(ShellIcons.Terminal, null) },
            )
            ShellMenuItem(
                text = { Text("Select visible text") },
                leadingIcon = { ShellIcon(ShellIcons.SelectAll, null) },
                onClick = {
                    expanded = false
                    onSelect()
                },
            )
            ShellMenuItem(
                text = { Text("Paste from clipboard") },
                leadingIcon = { ShellIcon(ShellIcons.ContentPaste, null) },
                enabled = connected,
                onClick = {
                    expanded = false
                    onPaste()
                },
            )
            if (hasSnippets) {
                ShellMenuItem(
                    text = { Text("Run a snippet") },
                    leadingIcon = { ShellIcon(ShellIcons.DataObject, null) },
                    enabled = connected,
                    onClick = {
                        expanded = false
                        onSnippets()
                    },
                )
            }
            if (hasHistory) {
                ShellMenuItem(
                    text = { Text("Run from history") },
                    leadingIcon = { ShellIcon(ShellIcons.History, null) },
                    enabled = connected,
                    onClick = {
                        expanded = false
                        onHistory()
                    },
                )
            }
            ShellMenuItem(
                text = {
                    Text(if (shortcutsVisible) "Hide shortcut keys" else "Show shortcut keys")
                },
                leadingIcon = { ShellIcon(ShellIcons.MoreHoriz, null) },
                onClick = {
                    expanded = false
                    onToggleShortcuts()
                },
            )
            if (!shortcutsVisible) {
                ShellMenuItem(
                    text = { Text(keyboardLabel(imeVisible)) },
                    leadingIcon = { ShellIcon(keyboardIcon(imeVisible), null) },
                    onClick = {
                        expanded = false
                        onToggleKeyboard()
                    },
                )
            }
            HorizontalDivider(color = CardBorder)
            ShellMenuItem(
                text = { Text("Close session", color = ShellColors.Danger) },
                leadingIcon = { ShellIcon(ShellIcons.Close, null, tint = ShellColors.Danger) },
                onClick = {
                    expanded = false
                    onClose()
                },
            )
        }
    }
}


@Composable
internal fun TerminalKeyBar(
    selected: String,
    imeVisible: Boolean,
    onKeyboard: () -> Unit,
    layout: ShortcutLayout,
    customize: () -> Unit,
    enabled: (Shortcut) -> Boolean,
    onUpload: (() -> Unit)? = null,
    uploadAvailable: Boolean = true,
    terminalBackground: androidx.compose.ui.graphics.Color = ShellColors.Ink,
    /** The connection bar sits directly above; draw both as one box. */
    joined: Boolean = false,
    /** With [joined], the expanded tray is shown here, above the connection bar, instead of inline. */
    joinedTray: MutableState<(@Composable () -> Unit)?>? = null,
    keyboardLocked: Boolean = false,
    onLockKeyboard: (() -> Unit)? = null,
    onKey: (Shortcut) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val quick = remember(layout) { layout.inArea(KeyArea.Bar) }
    val extra = remember(layout) { layout.inArea(KeyArea.Menu) }
    fun armed(k: Shortcut) = k.kind == KeyKind.BuiltIn && k.value == selected
    BackHandler(enabled = expanded && !imeVisible) { expanded = false }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val inline = maxHeight >= 115.dp
        val tray: @Composable () -> Unit = {
            MoreKeysTray(
                extra,
                armed = ::armed,
                enabled = enabled,
                customize = { expanded = false; customize() },
                onKey = { k ->
                    // Keep the tray open for repeated navigation and multi-key shortcuts.
                    // An action with its own review UI should release the tray first.
                    if (k.kind == KeyKind.Snippet) expanded = false
                    onKey(k)
                },
            )
        }
        val hoisted = joined && joinedTray != null
        if (joinedTray != null) {
            val show = hoisted && expanded && inline
            SideEffect { joinedTray.value = if (show) tray else null }
            DisposableEffect(joinedTray) { onDispose { joinedTray.value = null } }
        }
        Column(
            Modifier.fillMaxWidth().background(terminalBackground)
                .padding(start = 6.dp, end = 6.dp, top = if (joined) 0.dp else 3.dp, bottom = 3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            // A joined rail hands the expanded tray to the connection bar so the merged box stays intact.
            if (expanded && inline && !hoisted) {
                Box(Modifier.weight(1f, fill = false).fillMaxWidth(), contentAlignment = Alignment.Center) { tray() }
            }
            ShortcutRail(
                quick,
                shape = if (joined) JoinedBottomShape else TerminalTrayShape,
                modifier = if (joined) Modifier.offset(y = (-1).dp) else Modifier,
                first = {
                    Box {
                        if (selected.isNotEmpty() && quick.none(::armed)) {
                        IconButton({ expanded = !expanded }, Modifier.size(44.dp)) {
                            Box(Modifier.size(34.dp).clip(TerminalKeyShape).background(ShellColors.AccentSurface),
                                contentAlignment = Alignment.Center) {
                                Text(selected, Modifier.semantics { contentDescription = "More keys, $selected armed" },
                                    color = ShellColors.Accent, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    } else DockIcon(ShellIcons.MoreHoriz, "More keys", { expanded = !expanded },
                        tint = if (expanded) ShellColors.Accent else ShellColors.TextLo,
                        highlighted = expanded, modifier = Modifier.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" })
                        if (expanded && !inline) {
                            val width = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp - 28)
                                .coerceIn(200, 340).dp
                            DropdownMenu(
                                expanded = true, onDismissRequest = { expanded = false },
                                modifier = Modifier.width(width).heightIn(max = 234.dp),
                                shape = TerminalTrayShape, border = BorderStroke(1.dp, CardBorder),
                                containerColor = ShellColors.Surface,
                                properties = androidx.compose.ui.window.PopupProperties(focusable = false),
                            ) {
                                ShellMenuItem({ Text("Customize shortcut keys") }, {
                                    expanded = false
                                    customize()
                                }, leadingIcon = { ShellIcon(ShellIcons.Tune, null) })
                                for (row in shortcutRows(extra, 4)) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        for ((key, span) in row) {
                                            TerminalKey(key, armed(key), Modifier.weight(span.toFloat()), enabled(key)) {
                                                expanded = false
                                                onKey(key)
                                            }
                                        }
                                        val used = row.sumOf { it.second }
                                        if (used < 4) Spacer(Modifier.weight((4 - used).toFloat()))
                                    }
                                }
                            }
                        }
                    }
                },
                last = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onLockKeyboard != null) DockIcon(ShellIcons.Lock,
                            if (keyboardLocked) "Unlock keyboard" else "Lock keyboard", onLockKeyboard,
                            tint = if (keyboardLocked) ShellColors.Accent else ShellColors.TextLo, highlighted = keyboardLocked,
                            modifier = Modifier.semantics { stateDescription = if (keyboardLocked) "Locked" else "Unlocked" })
                        if (onUpload != null) DockIcon(ShellIcons.FileUpload, "Upload file to server",
                            onUpload, tint = ShellColors.Online, enabled = uploadAvailable)
                        DockIcon(keyboardIcon(imeVisible), keyboardLabel(imeVisible), onKeyboard,
                            tint = ShellColors.Accent, highlighted = imeVisible)
                    }
                },
            ) { k ->
                TerminalKey(k, armed(k), Modifier.width(railWidth(k)), enabled(k)) { onKey(k) }
            }
        }
    }
}

@Composable
private fun MoreKeysTray(
    keys: List<Shortcut>,
    armed: (Shortcut) -> Boolean,
    enabled: (Shortcut) -> Boolean,
    customize: () -> Unit,
    onKey: (Shortcut) -> Unit,
) {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val scroll = rememberLazyListState()
    val thumb = ShellColors.TextLo.copy(alpha = .54f)
    Surface(
        Modifier.widthIn(max = 284.dp).fillMaxWidth().heightIn(max = 228.dp).testTag("more-keys-tray"),
        shape = TerminalTrayShape, color = ShellColors.Surface, border = BorderStroke(1.dp, CardBorder),
    ) {
        BoxWithConstraints(Modifier.padding(start = 8.dp, end = 5.dp, top = 2.dp, bottom = 5.dp)) {
            val columns = ((maxWidth.value - 5) / (58f * fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, 4)
            val rows = remember(keys, columns) { shortcutRows(keys, columns) }
            Column {
                Row(Modifier.fillMaxWidth().heightIn(min = 38.dp).clip(TerminalKeyShape)
                    .clickable(role = Role.Button, onClick = customize).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShellIcon(ShellIcons.Tune, null, Modifier.size(17.dp), tint = ShellColors.Accent)
                    Text("Customize shortcut keys", Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge, color = ShellColors.TextHi)
                }
                if (rows.isEmpty()) {
                    Text("No extra keys. Add them in Customize.", Modifier.padding(8.dp),
                        style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
                } else {
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = ShortcutKeyMinHeight * 4 + ShortcutRowGap * 3).testTag("extra-shortcut-scroll")
                            .drawWithContent {
                                drawContent()
                                val info = scroll.layoutInfo
                                if ((scroll.canScrollBackward || scroll.canScrollForward) && info.totalItemsCount > 0) {
                                    val row = info.visibleItemsInfo.firstOrNull()
                                    val rowSize = (row?.size ?: 0).coerceAtLeast(1)
                                    val pitch = rowSize + ShortcutRowGap.toPx()
                                    val total = pitch * info.totalItemsCount - ShortcutRowGap.toPx()
                                    val thumbHeight = (size.height * size.height / total).coerceAtLeast(9.dp.toPx())
                                        .coerceAtMost(size.height)
                                    val progress = ((scroll.firstVisibleItemIndex * pitch +
                                        scroll.firstVisibleItemScrollOffset) / (total - size.height).coerceAtLeast(1f))
                                        .coerceIn(0f, 1f)
                                    drawRoundRect(
                                        thumb, Offset(size.width - 2.dp.toPx(), (size.height - thumbHeight) * progress),
                                        Size(2.dp.toPx(), thumbHeight), CornerRadius(1.dp.toPx()))
                                }
                            },
                        state = scroll,
                        contentPadding = PaddingValues(end = 5.dp),
                        verticalArrangement = Arrangement.spacedBy(ShortcutRowGap),
                    ) {
                        items(rows, key = { row -> row.first().first.id }) { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for ((k, span) in row) {
                                    TerminalKey(k, armed(k), Modifier.weight(span.toFloat()), enabled(k)) { onKey(k) }
                                }
                                val used = row.sumOf { it.second }
                                if (used < columns) Spacer(Modifier.weight((columns - used).toFloat()))
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun shortcutRows(keys: List<Shortcut>, columns: Int): List<List<Pair<Shortcut, Int>>> {
    val count = columns.coerceIn(1, 4)
    val rows = mutableListOf<List<Pair<Shortcut, Int>>>()
    val row = mutableListOf<Pair<Shortcut, Int>>()
    var remaining = count
    for (key in keys) {
        val length = key.label.length + if (key.symbol != KeySymbol.None) 2 else 0
        val span = ((length + 4) / 6 + if (length >= 7) 1 else 0).coerceIn(1, count)
        if (span > remaining) {
            rows.add(row.toList())
            row.clear()
            remaining = count
        }
        row += key to span
        remaining -= span
    }
    if (row.isNotEmpty()) rows += row.toList()
    return rows
}

@Composable
private fun railWidth(k: Shortcut): Dp {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    if (k.kind == KeyKind.BuiltIn && fontScale <= 1.2f) return 38.dp
    val icon = if (k.symbol == KeySymbol.None) 0 else 16
    return (k.label.length * 8 * fontScale + 12 + icon).coerceIn(38f, 146f).dp
}

@Composable
private fun ShortcutRail(
    keys: List<Shortcut>,
    shape: androidx.compose.ui.graphics.Shape = TerminalTrayShape,
    modifier: Modifier = Modifier,
    first: @Composable () -> Unit,
    last: @Composable () -> Unit,
    content: @Composable (Shortcut) -> Unit,
) {
    Surface(
        modifier.fillMaxWidth(),
        color = ShellColors.Surface, shape = shape, border = BorderStroke(1.dp, CardBorder),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = TerminalControlHeight).padding(horizontal = 1.dp),
            verticalAlignment = Alignment.CenterVertically) {
            first()
            LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
                contentPadding = PaddingValues(horizontal = 1.dp)) {
                items(keys, key = { it.id }) { content(it) }
            }
            last()
        }
    }
}

@Composable
internal fun ShortcutPreview(layout: ShortcutLayout, modifier: Modifier = Modifier) {
    Box(modifier) {
        ShortcutRail(
            layout.inArea(KeyArea.Bar),
            first = {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    ShellIcon(ShellIcons.MoreHoriz, "More keys preview", Modifier.size(18.dp), tint = ShellColors.TextLo)
                }
            },
            last = {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    ShellIcon(ShellIcons.Keyboard, null, Modifier.size(18.dp), tint = ShellColors.Accent)
                }
            },
        ) { key ->
            Box(Modifier.width(railWidth(key)).heightIn(min = TerminalControlHeight),
                contentAlignment = Alignment.Center) { KeyFace(key, modifier = Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
internal fun KeyAccent.tint() =
    when (this) {
        KeyAccent.Default -> ShellColors.Accent
        KeyAccent.Mint -> ShellColors.Online
        KeyAccent.Sky -> ShellColors.Sky
        KeyAccent.Amber -> ShellColors.Amber
    }

internal fun KeySymbol.image() =
    when (this) {
        KeySymbol.None -> null
        KeySymbol.Bolt -> ShellIcons.Bolt
        KeySymbol.Star -> ShellIcons.Star
        KeySymbol.Code -> ShellIcons.Code
        KeySymbol.Terminal -> ShellIcons.Terminal
    }

@Composable
internal fun KeyFace(k: Shortcut, modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true) {
    val custom = k.kind != KeyKind.BuiltIn
    val accent = k.accent.tint()
    val tint =
        when {
            !enabled -> ShellColors.TextLo.copy(alpha = .55f)
            selected -> ShellColors.Ink
            custom -> accent
            else -> ShellColors.TextHi
        }
    val fill =
        when {
            selected -> ShellColors.Accent
            custom -> accent.copy(alpha = .14f)
            else -> ShellColors.Raised
        }
    Row(
        modifier.widthIn(min = 34.dp, max = 168.dp).heightIn(min = 32.dp)
            .clip(TerminalKeyShape)
            .background(fill)
            .border(1.dp, tint.copy(alpha = .13f), TerminalKeyShape)
            .padding(horizontal = if (custom) 5.dp else 3.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        val rotation =
            if (custom) null
            else
                when (k.label) {
                    "←" -> -90f
                    "↑" -> 0f
                    "↓" -> 180f
                    "→" -> 90f
                    else -> null
                }
        if (rotation != null)
            ShellIcon(ShellIcons.ArrowUpward, null, Modifier.size(17.dp).rotate(rotation), tint)
        else {
            k.symbol.image()?.let { ShellIcon(it, null, Modifier.size(16.dp), tint) }
            Text(
                k.label,
                color = tint,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono),
                textAlign = TextAlign.Center,
                maxLines = if (custom) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TerminalKey(
    k: Shortcut,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val label = k.label
    val description =
        when (label) {
            "←" -> "Left arrow"
            "↑" -> "Up arrow"
            "↓" -> "Down arrow"
            "→" -> "Right arrow"
            "PgUp" -> "Page up"
            "PgDn" -> "Page down"
            else -> label
        }
    val action =
        if (k.kind == KeyKind.BuiltIn && (label == "Ctrl" || label == "Alt")) {
            Modifier.toggleable(selected, enabled = enabled, role = Role.Switch, onValueChange = { onClick() })
        } else {
            Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        }
    Box(
        modifier
            .sizeIn(minWidth = 38.dp, minHeight = ShortcutKeyMinHeight)
            .then(action)
            .semantics { contentDescription = description }
            .padding(vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        KeyFace(k, Modifier.fillMaxWidth(), selected, enabled)
    }
}

private fun keyboardIcon(visible: Boolean) =
    if (visible) ShellIcons.KeyboardHide else ShellIcons.Keyboard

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
    val ordered =
        remember(entries, sorted) {
            if (sorted) entries.sortedBy { entryTitle(it).lowercase() } else entries
        }
    val results =
        remember(ordered, query) {
            val term = query.trim()
            ordered.filter {
                entryTitle(it).contains(term, ignoreCase = true) ||
                    entryDetail(it).contains(term, ignoreCase = true)
            }
        }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                color = ShellColors.Surface,
                shape = com.shelly.app.ui.theme.CardShape,
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            title,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        IconButton(onDismiss) { ShellIcon(ShellIcons.Close, "Close picker") }
                    }
                    SearchField(query, { query = it }, searchLabel)
                    if (results.isEmpty()) {
                        Text(
                            if (entries.isEmpty()) emptyText else "No matches",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ShellColors.TextLo,
                            modifier = Modifier.padding(8.dp),
                        )
                    } else {
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                            items(results, key = entryKey) { entry ->
                                Column(
                                    Modifier.fillMaxWidth()
                                        .clip(ControlShape)
                                        .clickable(role = Role.Button) { onSelect(entry) }
                                        .heightIn(min = 52.dp)
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        entryTitle(entry),
                                        style =
                                            if (monospaceTitle)
                                                MaterialTheme.typography.bodyMedium.copy(
                                                    fontFamily = Mono
                                                )
                                            else MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        entryDetail(entry),
                                        color = ShellColors.TextLo,
                                        style =
                                            MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = Mono
                                            ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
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
        Text(
            text,
            Modifier.fillMaxWidth()
                .heightIn(max = 200.dp)
                .clip(ControlShape)
                .background(ShellColors.Ink)
                .verticalScroll(rememberScrollState())
                .padding(10.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
            color = ShellColors.TextHi,
        )
    }
}
