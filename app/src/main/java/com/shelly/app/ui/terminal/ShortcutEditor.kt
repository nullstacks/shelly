package com.shelly.app.ui.terminal

import com.shelly.app.ui.design.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.shelly.app.data.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.navigation.*
import com.shelly.app.ui.theme.*
import java.util.UUID
import kotlinx.coroutines.delay

private data class Drop(val key: String, val after: Boolean)

private fun LazyListState.dropAt(y: Float): Drop? {
    val info =
        layoutInfo.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset + it.size / 2f - y) }
            ?: return null
    return Drop(info.key as String, y >= info.offset + info.size / 2f)
}

/** Null when the destination is full. */
private fun ShortcutLayout.dropped(key: Shortcut, drop: Drop): ShortcutLayout? {
    val header = KeyArea.entries.find { it.name == drop.key }
    if (header != null) return if (fits(key, header)) place(key, header, 0) else null
    val target = items.find { it.id == drop.key } ?: return this
    if (target == key) return this
    if (!fits(key, target.area)) return null
    val position = inArea(target.area).filterNot { it == key }.indexOf(target)
    return place(key, target.area, position + if (drop.after) 1 else 0)
}

@Composable
internal fun ShortcutEditor(onSaved: (ShortcutLayout) -> Unit = {}, agents: Boolean = false, back: () -> Unit) {
    val title = if (agents) "Agent keys" else "Shortcut keys"
    val loaded = remember { runCatching { if (agents) storage.agentShortcuts() else storage.shortcuts() } }
    val original = loaded.getOrNull()
    if (original == null) {
        Page(title, back) {
            Panel(
                "Couldn’t read shortcut keys",
                "Unlock your device and try again. Your saved keys haven’t changed.",
                ShellIcons.Lock,
            )
        }
        return
    }
    val snippets by ServiceLocator.repo.snippets.collectAsState()
    val settings by ServiceLocator.repo.settings.collectAsState()
    var draft by remember { mutableStateOf(original) }
    // Keeps keys that agents do not have behind the rest, so positions match the list on screen.
    fun change(next: ShortcutLayout) { draft = if (agents) next.forAgents() else next }
    var error by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Shortcut?>(null) }
    var editing by remember { mutableStateOf<Shortcut?>(null) }
    var full by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    fun close() {
        if (draft != original) discard = true else back()
    }
    BackHandler { close() }
    if (creating || editing != null) {
        val old = editing
        val cancel = {
            editing = null
            creating = false
        }
        BackHandler(onBack = cancel)
        val places = KeyArea.entries.filter { area ->
            area != KeyArea.Pinned || old?.area == area || draft.inArea(area).size < PinnedLimit
        }
        ShortcutForm(old, snippets, places, cancel) { item ->
            val index =
                if (old?.area == item.area) draft.inArea(item.area).indexOf(old) else Int.MAX_VALUE
            change(draft.place(item, item.area, index))
            cancel()
        }
        return
    }
    val feedback = LocalHapticFeedback.current
    var dragging by remember { mutableStateOf<Shortcut?>(null) }
    var y by remember { mutableFloatStateOf(0f) }
    val drop by remember { derivedStateOf { if (dragging == null) null else list.dropAt(y) } }
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    LaunchedEffect(dragging) {
        if (dragging != null)
            while (true) {
                val end = list.layoutInfo.viewportEndOffset
                val distance =
                    when {
                        y < edge -> y - edge
                        y > end - edge -> y - end + edge
                        else -> 0f
                    }
                if (distance != 0f) list.scrollBy(distance.coerceIn(-edge, edge) * .13f)
                delay(16)
            }
    }
    ConstrainedContent(Modifier.statusBarsPadding().navigationBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.padding(start = PageGutter - 2.dp, end = PageGutter, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WorkspaceBack(::close)
                Text(
                    title,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                )
                ShellyFloatingBar {
                    ShellyIconButton({ confirmReset = true }) {
                        ShellIcon(ShellIcons.Restart, if (agents) "Reset agent keys" else "Reset shortcut keys")
                    }
                }
                ShellyButton({
                    runCatching { storage.note(if (agents) AgentShortcutNote else ShortcutNote, draft.encode()) }
                        .onFailure { error = true }
                        .onSuccess {
                            onSaved(draft)
                            back()
                        }
                }) {
                    Text("Save")
                }
            }
            if (error) Text("Couldn’t save shortcut keys. Try again.", color = ShellColors.Danger)
            ShortcutPreview(draft, agents = agents, modifier = Modifier.fillMaxWidth().padding(horizontal = PageGutter).testTag("shortcut-preview"))
            Text(
                if (full) "Pinned keys is full. Move one out first, then try again."
                else if (agents) "Hold and drag to reorder or move between sections. Changes apply to all agents. Your shell keys stay the same."
                else "Hold and drag to reorder or move between sections. Changes apply to all sessions.",
                Modifier.padding(horizontal = PageGutter, vertical = 10.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = if (full) ShellColors.Amber else ShellColors.TextLo,
            )
            Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = PageGutter)) {
                LazyColumn(
                    Modifier.fillMaxSize().testTag("shortcut-list").pointerInput(
                        list,
                        settings.haptics,
                    ) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { point ->
                                y = point.y
                                full = false
                                val hit = list.dropAt(y)
                                dragging = draft.items.find { it.id == hit?.key }
                                if (dragging != null && settings.haptics)
                                    feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDrag = { change, _ ->
                                if (dragging != null) {
                                    change.consume()
                                    y = change.position.y
                                }
                            },
                            onDragEnd = {
                                dragging?.let { key ->
                                    list.dropAt(y)?.let {
                                        val next = draft.dropped(key, it)
                                        full = next == null
                                        if (next != null) change(next)
                                    }
                                }
                                dragging = null
                            },
                            onDragCancel = { dragging = null },
                        )
                    },
                    state = list,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    KeyArea.entries.forEach { area ->
                        val group = draft.inArea(area).filter { !agents || it.forAgents }
                        item(key = area.name) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 42.dp)
                                    .background(
                                        if (drop?.key == area.name) ShellColors.AccentSurface
                                        else androidx.compose.ui.graphics.Color.Transparent,
                                        ControlShape,
                                    )
                                    .padding(horizontal = CardInset)
                                    .semantics { heading() },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(area.title, style = MaterialTheme.typography.titleMedium)
                                    if (area == KeyArea.Pinned) Text(if (agents) "First on the bar. Keyboard stays at the end." else "Always visible at the end of the bar",
                                        style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
                                }
                                Text(
                                    if (group.isEmpty()) "Drop here"
                                    else if (area == KeyArea.Pinned) "${group.size} of $PinnedLimit"
                                    else if (area == KeyArea.Available) "${group.size} hidden"
                                    else group.size.toString(),
                                    color = ShellColors.TextLo,
                                )
                            }
                        }
                        itemsIndexed(group, key = { _, item -> item.id }) { i, k ->
                            val here = drop?.takeIf { it.key == k.id }
                            val snippet = snippets.firstOrNull { it.id == k.value }
                            Box(Modifier.animateItem().testTag("shortcut-" + k.id)) {
                                ShortcutRow(
                                    k,
                                    i,
                                    group.size,
                                    snippet,
                                    dragging == k,
                                    fits = { draft.fits(k, it) },
                                    move = { dest, index -> full = false; change(draft.place(k, dest, index)) },
                                    edit = { editing = k },
                                    remove = { deleting = k },
                                )
                                if (here != null)
                                    HorizontalDivider(
                                        Modifier.align(
                                            if (here.after) Alignment.BottomCenter
                                            else Alignment.TopCenter
                                        ),
                                        2.dp,
                                        ShellColors.Accent,
                                    )
                            }
                        }
                    }
                }
                dragging?.let {
                    Surface(
                        Modifier.align(Alignment.TopCenter).offset {
                            IntOffset(0, y.toInt() - 24.dp.roundToPx())
                        },
                        color = ShellColors.AccentSurface,
                        shape = ControlShape,
                        shadowElevation = 6.dp,
                    ) {
                        Box(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) { KeyFace(it) }
                    }
                }
            }
            ShellySecondaryButton(
                { creating = true },
                Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 10.dp),
            ) {
                ShellIcon(ShellIcons.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("New shortcut")
            }
        }
    }
    if (confirmReset)
        ShellyConfirmation(
            "Reset shortcut keys?",
            "Restore the original bar and menu. Custom shortcuts move to Available.",
            { confirmReset = false },
        ) {
            change(draft.reset())
        }
    if (discard)
        ShellyConfirmation(
            "Discard changes?",
            "Your saved shortcut layout will stay the same.",
            { discard = false },
            accept = back,
        )
    deleting?.let { key ->
        ShellyConfirmation(
            "Delete ${key.label}?",
            "This removes the shortcut when you save. Linked snippets are kept.",
            { deleting = null },
        ) {
            draft = ShortcutLayout(draft.items - key)
        }
    }
}

@Composable
private fun ShortcutRow(
    k: Shortcut,
    i: Int,
    count: Int,
    snippet: Snippet?,
    dragging: Boolean,
    fits: (KeyArea) -> Boolean,
    move: (KeyArea, Int) -> Unit,
    edit: () -> Unit,
    remove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val custom = k.id.startsWith("custom:")
    val options =
        buildList<Pair<String, () -> Unit>> {
            if (i > 0) add("Move earlier" to { move(k.area, i - 1) })
            if (i < count - 1) add("Move later" to { move(k.area, i + 1) })
            for (area in KeyArea.entries) if (area != k.area && fits(area))
                add("Move to ${area.title}" to { move(area, Int.MAX_VALUE) })
            if (custom) {
                add("Edit" to edit)
                add("Delete" to remove)
            }
        }
    Row(
        Modifier.fillMaxWidth()
            .alpha(if (dragging) .35f else 1f)
            .background(ShellColors.Surface, TerminalKeyShape)
            .border(BorderStroke(1.dp, CardBorder), TerminalKeyShape)
            .semantics {
                customActions =
                    options.map { (label, action) ->
                        CustomAccessibilityAction(label) {
                            action()
                            true
                        }
                    }
            }
            .padding(start = CardInset, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val gripColor = ShellColors.TextLo
        Canvas(Modifier.size(14.dp, 22.dp)) {
            for (x in listOf(.25f, .75f)) for (y in listOf(.18f, .5f, .82f)) drawCircle(
                gripColor,
                1.6.dp.toPx(),
                androidx.compose.ui.geometry.Offset(size.width * x, size.height * y),
            )
        }
        KeyFace(k)
        val detail =
            when (k.kind) {
                KeyKind.BuiltIn ->
                    when (k.label) {
                        "↑" -> "Up"
                        "↓" -> "Down"
                        "←" -> "Left"
                        "→" -> "Right"
                        "Ctrl",
                        "Alt" -> "Modifier"
                        else -> "Key"
                    }
                KeyKind.Snippet -> snippet?.title ?: "Missing snippet · edit to relink"
                KeyKind.Insert -> "Insert text"
                KeyKind.Action -> if (k.action == KeyAction.Assistant) "${k.label} · while AI is on" else k.label
                else -> k.value
            }
        Text(
            detail,
            Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = ShellColors.TextLo,
        )
        Box {
            ShellyIconButton({ menu = true }) { ShellIcon(ShellIcons.MoreVert, "Manage ${k.label}") }
            ShellyMenu(menu, { menu = false }) {
                options.forEach { (label, action) ->
                    ShellyMenuItem(
                        { Text(label) },
                        {
                            menu = false
                            action()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutForm(
    old: Shortcut?,
    snippets: List<Snippet>,
    places: List<KeyArea>,
    back: () -> Unit,
    apply: (Shortcut) -> Unit,
) {
    val id = remember { old?.id ?: "custom:" + UUID.randomUUID() }
    var label by remember { mutableStateOf(old?.label.orEmpty()) }
    var kind by remember { mutableStateOf(old?.kind ?: KeyKind.Combo) }
    var area by remember { mutableStateOf(old?.area ?: KeyArea.Menu) }
    var accent by remember { mutableStateOf(old?.accent ?: KeyAccent.Sky) }
    var icon by remember { mutableStateOf(old?.symbol ?: KeySymbol.Bolt) }
    fun initial(type: KeyKind, fallback: String) =
        old?.takeIf { it.kind == type }?.value ?: fallback
    var combo by remember { mutableStateOf(initial(KeyKind.Combo, "Ctrl+C")) }
    var special by remember { mutableStateOf(initial(KeyKind.Special, "Esc")) }
    var insert by remember { mutableStateOf(initial(KeyKind.Insert, "")) }
    var snippet by remember {
        mutableStateOf(initial(KeyKind.Snippet, snippets.firstOrNull()?.id.orEmpty()))
    }
    val value =
        when (kind) {
            KeyKind.Combo -> combo
            KeyKind.Special -> special
            KeyKind.Insert -> insert
            KeyKind.Snippet -> snippet
            else -> ""
        }
    val key = Shortcut(id, label.trim(), kind, value, area, icon, accent)
    Page(if (old == null) "New shortcut" else "Edit shortcut", back) {
        Panel("Appearance", symbol = ShellIcons.Palette) {
            KeyFace(key.copy(label = key.label.ifBlank { "Preview" }))
            ShellyField(
                label,
                { label = it.take(18) },
                Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Label") },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(ListGap)) {
                for (s in KeySymbol.entries) ShellyFilter(
                    s == icon,
                    { icon = s },
                    {
                        val image = s.image()
                        if (image == null) Text("No icon")
                        else ShellIcon(image, s.name, Modifier.size(20.dp))
                    },
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(ListGap)) {
                for (c in KeyAccent.entries) ShellyFilter(
                    c == accent,
                    { accent = c },
                    { Text(c.name, color = c.tint()) },
                )
            }
        }
        Panel("Action", symbol = ShellIcons.Keyboard) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(ListGap)) {
                for (k in KeyKind.entries.filter { it != KeyKind.BuiltIn && it != KeyKind.Action }) ShellyFilter(
                    k == kind,
                    { kind = k },
                    { Text(k.title) },
                )
            }
            when (kind) {
                KeyKind.Combo -> {
                    Actions {
                        for (m in listOf("Ctrl", "Alt")) ShellyFilter(
                            combo.startsWith(m),
                            { combo = m + "+" + combo.last() },
                            { Text(m) },
                        )
                        ShortcutLetter(combo.last()) { combo = combo.dropLast(1) + it }
                    }
                    Text(
                        when (combo) {
                            "Ctrl+C" -> "Interrupts the current command in most shells."
                            "Ctrl+M",
                            "Ctrl+J" -> "May submit the current command immediately."
                            "Ctrl+D" -> "May exit the shell at an empty prompt."
                            else -> "Sends $combo immediately to the active session."
                        },
                        color = ShellColors.TextLo,
                    )
                }
                KeyKind.Special ->
                    ChoiceMenu(special, shortcutKeys, ShellIcons.Keyboard, "Choose key") {
                        special = it
                    }
                KeyKind.Insert -> {
                    ShellyField(
                        insert,
                        { insert = it.take(512) },
                        Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = insert.isNotEmpty() && !key.copy(label = "Text").valid(),
                        label = { Text("Text to insert") },
                    )
                    Text(
                        "One line without control characters. Enter stays manual. Avoid storing secrets.",
                        color = ShellColors.TextLo,
                    )
                }
                KeyKind.Snippet -> {
                    Text(
                        if (snippets.isEmpty()) "Create a snippet in Library first."
                        else "Fill in variables and review before running.",
                        color = ShellColors.TextLo,
                    )
                    for (s in snippets) ShellyFilter(
                        snippet == s.id,
                        { snippet = s.id },
                        { Text(s.title) },
                    )
                }
                else -> Unit
            }
        }
        Text("Placement", Modifier.padding(start = CardInset), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (a in places) ShellyFilter(area == a, { area = a }, { Text(a.title) })
        }
        ShellyButton(
            { apply(key) },
            Modifier.fillMaxWidth(),
            enabled = key.valid() && (kind != KeyKind.Snippet || snippets.any { it.id == snippet }),
        ) {
            Text(if (old == null) "Add shortcut" else "Apply changes")
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShortcutLetter(current: Char, select: (Char) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ShellyTextButton({ open = true }) {
        ShellIcon(ShellIcons.compact(ShellIcons.Keyboard), "Letter", Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(current.toString(), style = MaterialTheme.typography.titleMedium)
        ShellIcon(ShellIcons.compact(ShellIcons.ExpandMore), null, Modifier.size(16.dp))
    }
    if (!open) return
    ShellySheet({ open = false }) {
        SheetHeader("Choose letter", "Cancel") { open = false }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false).padding(horizontal = 12.dp)) {
            val columns = (maxWidth / maxOf(48.dp, with(LocalDensity.current) { 26.sp.toDp() + 14.dp }))
                .toInt().coerceIn(1, 7)
            val cellWidth = maxWidth / columns
            Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                for (letters in ('A'..'Z').toList().chunked(columns)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        for (letter in letters) {
                            val chosen = current == letter
                            Box(Modifier.width(cellWidth).heightIn(min = 50.dp)
                                .selectable(chosen, role = Role.RadioButton) { open = false; select(letter) }
                                .padding(3.dp).background(
                                    if (chosen) ShellColors.Accent else ShellColors.Raised, RoundedCornerShape(13.dp))
                                .heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                                Text(letter.toString(), style = MaterialTheme.typography.titleMedium,
                                    color = if (chosen) MaterialTheme.colorScheme.onPrimary else ShellColors.TextHi)
                            }
                        }
                    }
                }
            }
        }
    }
}
