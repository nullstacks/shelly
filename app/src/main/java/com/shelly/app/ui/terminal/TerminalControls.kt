package com.shelly.app.ui.terminal

import com.shelly.app.ui.design.*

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
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.components.ShellyMenu
import com.shelly.app.ui.components.ShellyMenuItem
import com.shelly.app.ui.theme.ControlShape
import com.shelly.app.ui.theme.Mono
import com.shelly.app.ui.theme.ShellColors

internal val TerminalControlHeight = 40.dp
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
    /** Keyboard, lock and upload stay reachable here when the shortcut bar doesn't show them. */
    missing: List<KeyAction>,
    keyboardLocked: Boolean,
    canUpload: Boolean,
    onAction: (KeyAction) -> Unit,
    onClose: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        DockIcon(ShellIcons.MoreVert, "Terminal actions", { expanded = true })
        ShellyMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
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
                ShellyIconButton(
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
                ShellyIconButton(
                    { onFontSize((fontSize + 1).coerceAtMost(MaxTerminalFont)) },
                    enabled = fontSize < MaxTerminalFont,
                ) {
                    ShellIcon(ShellIcons.Add, "Larger text")
                }
            }
            HorizontalDivider(color = CardBorder)
            ShellyMenuItem(
                { Text("Find output") },
                {
                    expanded = false
                    onFind()
                },
                leadingIcon = { ShellIcon(ShellIcons.Search, null) },
            )
            ShellyMenuItem(
                { Text("Select last output") },
                {
                    expanded = false
                    onLast()
                },
                leadingIcon = { ShellIcon(ShellIcons.Terminal, null) },
            )
            ShellyMenuItem(
                text = { Text("Select visible text") },
                leadingIcon = { ShellIcon(ShellIcons.SelectAll, null) },
                onClick = {
                    expanded = false
                    onSelect()
                },
            )
            ShellyMenuItem(
                text = { Text("Paste from clipboard") },
                leadingIcon = { ShellIcon(ShellIcons.ContentPaste, null) },
                enabled = connected,
                onClick = {
                    expanded = false
                    onPaste()
                },
            )
            if (hasSnippets) {
                ShellyMenuItem(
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
                ShellyMenuItem(
                    text = { Text("Run from history") },
                    leadingIcon = { ShellIcon(ShellIcons.History, null) },
                    enabled = connected,
                    onClick = {
                        expanded = false
                        onHistory()
                    },
                )
            }
            ShellyMenuItem(
                text = {
                    Text(if (shortcutsVisible) "Hide shortcut keys" else "Show shortcut keys")
                },
                leadingIcon = { ShellIcon(ShellIcons.MoreHoriz, null) },
                onClick = {
                    expanded = false
                    onToggleShortcuts()
                },
            )
            for (action in missing) {
                ShellyMenuItem(
                    text = { Text(action.label(imeVisible, keyboardLocked)) },
                    leadingIcon = { ShellIcon(action.icon(imeVisible), null) },
                    enabled = action != KeyAction.Upload || canUpload,
                    onClick = {
                        expanded = false
                        onAction(action)
                    },
                )
            }
            HorizontalDivider(color = CardBorder)
            ShellyMenuItem(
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
    onAction: (KeyAction) -> Unit,
    layout: ShortcutLayout,
    customize: () -> Unit,
    enabled: (Shortcut) -> Boolean,
    shown: (KeyAction) -> Boolean = { true },
    terminalBackground: androidx.compose.ui.graphics.Color = ShellColors.Ink,
    /** The connection bar sits directly above; draw both as one box. */
    joined: Boolean = false,
    /** With [joined], the expanded tray is shown here, above the connection bar, instead of inline. */
    joinedTray: MutableState<(@Composable () -> Unit)?>? = null,
    keyboardLocked: Boolean = false,
    /** Stands before "More keys". */
    leading: (@Composable () -> Unit)? = null,
    /** Stands at the end, and places the keyboard button it is given. Other pinned keys then scroll with the rest, so they can't take its room. */
    trailing: (@Composable (@Composable () -> Unit) -> Unit)? = null,
    onKey: (Shortcut) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    fun keys(area: KeyArea) = layout.inArea(area).filter { key -> key.action?.let(shown) != false }
    val fixed = keys(KeyArea.Pinned)
    val pinned = if (trailing == null) fixed else fixed.filter { it.action == KeyAction.Keyboard }
    val quick = fixed - pinned.toSet() + keys(KeyArea.Bar)
    val extra = keys(KeyArea.Menu)
    fun press(k: Shortcut) = k.action?.let(onAction) ?: onKey(k)
    fun describe(k: Shortcut) = k.action?.label(imeVisible, keyboardLocked)
    val railKey: @Composable (Shortcut, Boolean) -> Unit = { k, pin ->
        val width = if (pin) pinnedWidth(k) else railWidth(k)
        val action = k.action
        if (action == null) TerminalKey(k, k.kind == KeyKind.BuiltIn && k.value == selected,
            if (pin) Modifier.width(width).padding(horizontal = 1.dp) else Modifier.width(width), enabled(k),
            short = pin && railWidth(k) > PinnedKeyWidth) { onKey(k) }
        else {
            val lit = when (action) {
                KeyAction.Lock -> keyboardLocked
                KeyAction.Keyboard -> imeVisible
                else -> false
            }
            DockIcon(action.icon(imeVisible), action.label(imeVisible, keyboardLocked), { onAction(action) },
                if (action == KeyAction.Lock) Modifier.semantics { stateDescription = if (keyboardLocked) "Locked" else "Unlocked" }
                else Modifier,
                tint = if (lit) ShellColors.Accent else action.tint(), highlighted = lit, enabled = enabled(k))
        }
    }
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
                    if (k.kind == KeyKind.Snippet || k.kind == KeyKind.Action) expanded = false
                    press(k)
                },
                describe = ::describe,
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
                shape = if (joined) JoinedBottomShape else TerminalBarShape,
                modifier = if (joined) Modifier.offset(y = (-1).dp) else Modifier,
                first = {
                    leading?.invoke()
                    Box {
                        if (selected.isNotEmpty() && (quick + pinned).none(::armed)) {
                        ShellyIconButton({ expanded = !expanded }, Modifier.size(DockSlotWidth, TerminalControlHeight)) {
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
                            ShellyMenu(
                                expanded = true, onDismissRequest = { expanded = false },
                                modifier = Modifier.width(width).heightIn(max = 234.dp),
                                properties = androidx.compose.ui.window.PopupProperties(focusable = false),
                            ) {
                                ShellyMenuItem({ Text("Customize shortcut keys") }, {
                                    expanded = false
                                    customize()
                                }, leadingIcon = { ShellIcon(ShellIcons.Tune, null) })
                                for (row in shortcutRows(extra, 4)) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        for ((key, span) in row) {
                                            TerminalKey(key, armed(key), Modifier.weight(span.toFloat()), enabled(key), describe(key)) {
                                                expanded = false
                                                press(key)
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
                    PinnedRow {
                        val keys: @Composable () -> Unit = { for (k in pinned) key(k.id) { railKey(k, true) } }
                        if (trailing == null) keys() else trailing(keys)
                    }
                },
            ) { k -> railKey(k, false) }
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
    describe: (Shortcut) -> String?,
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
                    ShellIcon(ShellIcons.compact(ShellIcons.Tune), null, Modifier.size(17.dp), tint = ShellColors.Accent)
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
                                    TerminalKey(k, armed(k), Modifier.weight(span.toFloat()), enabled(k), describe(k)) { onKey(k) }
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
        val length = key.label.length + if (key.symbol != KeySymbol.None || key.kind == KeyKind.Action) 2 else 0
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
    if (k.kind == KeyKind.Action) return DockSlotWidth
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    if (k.kind == KeyKind.BuiltIn && fontScale <= 1.2f) return 38.dp
    val icon = if (k.symbol == KeySymbol.None) 0 else 16
    return (k.label.length * 8 * fontScale + 12 + icon).coerceIn(38f, 146f).dp
}

@Composable
private fun ShortcutRail(
    keys: List<Shortcut>,
    shape: androidx.compose.ui.graphics.Shape = TerminalBarShape,
    modifier: Modifier = Modifier,
    first: @Composable () -> Unit,
    last: @Composable () -> Unit,
    content: @Composable (Shortcut) -> Unit,
) {
    com.shelly.app.ui.components.GlassSurface(modifier = modifier.fillMaxWidth(), shape = shape) {
        Row(Modifier.fillMaxWidth().heightIn(min = TerminalControlHeight).padding(horizontal = 1.dp),
            verticalAlignment = Alignment.CenterVertically) {
            first()
            val scroll = rememberLazyListState()
            LazyRow(Modifier.weight(1f).edgeFade(scroll).testTag("shortcut-rail"), state = scroll, horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
                contentPadding = PaddingValues(horizontal = 1.dp)) {
                items(keys, key = { it.id }) { content(it) }
            }
            last()
        }
    }
}

@Composable
internal fun ShortcutPreview(layout: ShortcutLayout, modifier: Modifier = Modifier, agents: Boolean = false) {
    // An agent's bar keeps only the keyboard button at the end. See [TerminalKeyBar].
    val (last, first) = layout.inArea(KeyArea.Pinned).partition { !agents || it.action == KeyAction.Keyboard }
    Box(modifier) {
        ShortcutRail(
            first + layout.inArea(KeyArea.Bar),
            first = {
                Box(Modifier.size(DockSlotWidth, TerminalControlHeight), contentAlignment = Alignment.Center) {
                    ShellIcon(ShellIcons.compact(ShellIcons.MoreHoriz), "More keys preview", Modifier.size(18.dp), tint = ShellColors.TextLo)
                }
            },
            last = {
                PinnedRow {
                    for (key in last) Box(
                        Modifier.width(pinnedWidth(key)).heightIn(min = TerminalControlHeight)
                            .testTag("preview-" + key.id), contentAlignment = Alignment.Center) {
                        if (key.kind == KeyKind.Action) KeyFace(key) else KeyFace(key, Modifier.fillMaxWidth().padding(horizontal = 1.dp), short = railWidth(key) > PinnedKeyWidth)
                    }
                }
            },
        ) { key ->
            Box(Modifier.width(railWidth(key)).heightIn(min = TerminalControlHeight),
                contentAlignment = Alignment.Center) { KeyFace(key, modifier = Modifier.fillMaxWidth()) }
        }
    }
}

/** Longer labels are cut so the scrolling keys keep some room on narrow phones. */
private val PinnedKeyWidth = 56.dp

@Composable
private fun pinnedWidth(k: Shortcut) = railWidth(k).coerceAtMost(PinnedKeyWidth) + if (k.kind == KeyKind.Action) 0.dp else 2.dp

@Composable
private fun PinnedRow(content: @Composable RowScope.() -> Unit) = Row(
    Modifier.testTag("pinned-keys"), verticalAlignment = Alignment.CenterVertically, content = content)

private fun KeyAction.icon(ime: Boolean = false) = when (this) {
    KeyAction.Lock -> ShellIcons.Lock
    KeyAction.Upload -> ShellIcons.FileUpload
    KeyAction.Keyboard -> if (ime) ShellIcons.KeyboardHide else ShellIcons.Keyboard
    KeyAction.Paste -> ShellIcons.ContentPaste
    KeyAction.Find -> ShellIcons.Search
    KeyAction.Snippets -> ShellIcons.DataObject
    KeyAction.Assistant -> ShellIcons.Assistant
}

private fun KeyAction.label(ime: Boolean, locked: Boolean) = when (this) {
    KeyAction.Lock -> if (locked) "Unlock keyboard" else "Lock keyboard"
    KeyAction.Upload -> "Upload file to server"
    KeyAction.Keyboard -> when { ime -> "Hide keyboard"; locked -> "Unlock and show keyboard"; else -> "Show keyboard" }
    KeyAction.Paste -> "Paste from clipboard"
    KeyAction.Find -> "Find output"
    KeyAction.Snippets -> "Run a snippet"
    KeyAction.Assistant -> "AI Assistant"
}

@Composable
private fun KeyAction.tint() = when (this) {
    KeyAction.Upload -> ShellColors.Online
    KeyAction.Keyboard, KeyAction.Assistant -> ShellColors.Accent
    else -> ShellColors.TextLo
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
internal fun KeyFace(k: Shortcut, modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true,
    named: Boolean = false, short: Boolean = false) {
    val action = k.action
    val custom = k.kind != KeyKind.BuiltIn && action == null
    val accent = k.accent.tint()
    val tint =
        when {
            !enabled -> ShellColors.TextLo.copy(alpha = .55f)
            selected -> ShellColors.Ink
            custom -> accent
            action != null && !named -> action.tint()
            else -> ShellColors.TextHi
        }
    val fill =
        when {
            selected -> ShellColors.Accent
            custom -> accent.copy(alpha = .14f)
            else -> ShellColors.Raised
        }
    Row(
        modifier.widthIn(min = 34.dp, max = 168.dp).heightIn(min = 34.dp)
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
            ShellIcon(ShellIcons.compact(ShellIcons.ArrowUpward), null, Modifier.size(17.dp).rotate(rotation), tint)
        else {
            (action?.icon() ?: k.symbol.image().takeUnless { short })?.let { ShellIcon(ShellIcons.compact(it), null, Modifier.size(16.dp), tint) }
            if (action == null || named) Text(
                k.label,
                color = tint,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono),
                textAlign = TextAlign.Center,
                maxLines = if (custom && !short) 2 else 1,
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
    spoken: String? = null,
    short: Boolean = false,
    onClick: () -> Unit,
) {
    val label = k.label
    val description =
        spoken ?: when (label) {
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
            .sizeIn(minWidth = 36.dp, minHeight = ShortcutKeyMinHeight)
            .then(action)
            .semantics { contentDescription = description }
            .padding(vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        KeyFace(k, Modifier.fillMaxWidth(), selected, enabled, named = true, short = short)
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
