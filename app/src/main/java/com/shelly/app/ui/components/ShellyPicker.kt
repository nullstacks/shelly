@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.shelly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.Host
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*

/** State belongs to each presentation. Callers own eligibility, ordering and the selection effect. */
@Composable
internal fun <T> ShellyPicker(
    title: String,
    searchLabel: String,
    entries: List<T>,
    entryKey: (T) -> String,
    matches: (T, String) -> Boolean,
    onDismiss: () -> Unit,
    emptyText: String = "No items",
    noMatches: String = "No matches",
    closeLabel: String = "Close picker",
    group: ((T) -> String)? = null,
    firstRow: (@Composable () -> Unit)? = null,
    row: @Composable (T) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.trim()
    val filtered = remember(entries, term, matches) {
        if (term.isEmpty()) entries else entries.filter { matches(it, term) }
    }
    Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = PageGutter).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            ShellyIconButton(onDismiss) { ShellIcon(ShellIcons.Close, closeLabel) }
        }
        ShellySearchBar(query, { query = it }, searchLabel, compact = true)
        // Reset scroll only when the filter changes. Rotation restores the current position.
        val list = key(term) { rememberLazyListState() }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 480.dp)
            .then(if (group == null) Modifier else Modifier.selectableGroup()), state = list) {
            if (firstRow != null && term.isEmpty()) item(contentType = "optional") { firstRow() }
            if (filtered.isEmpty()) item(contentType = "empty") {
                Text(if (entries.isEmpty()) emptyText else noMatches,
                    Modifier.padding(vertical = 20.dp), color = ShellColors.TextLo)
            }
            itemsIndexed(filtered, key = { _, item -> entryKey(item) }, contentType = { _, _ -> "choice" }) { i, entry ->
                val section = group?.invoke(entry)
                if (section != null && (i == 0 || section != group(filtered[i - 1]))) {
                    SectionLabel(section, topPadding = 8.dp, bottomPadding = 4.dp)
                } else if (i > 0) GroupDivider(if (group == null) CardInset else CardInset + RowIcon + ItemGap)
                row(entry)
            }
        }
    }
}

@Composable
internal fun <T> ShellyTextPicker(
    title: String, searchLabel: String, entries: List<T>, entryKey: (T) -> String,
    entryTitle: (T) -> String, entryDetail: (T) -> String, onDismiss: () -> Unit,
    onSelect: (T) -> Unit, sorted: Boolean = true, monospaceTitle: Boolean = false,
    emptyText: String = "No matches",
) {
    val ordered = remember(entries, sorted, entryTitle) {
        if (sorted) entries.sortedBy { entryTitle(it).lowercase() } else entries
    }
    ShellySheet(onDismiss) {
        ShellyPicker(title, searchLabel, ordered, entryKey, { item, term ->
            entryTitle(item).contains(term, true) || entryDetail(item).contains(term, true)
        }, onDismiss, emptyText) { item ->
            ShellyListRow(entryTitle(item), entryDetail(item),
                Modifier.clip(ControlShape).clickable(role = Role.Button) { onSelect(item) },
                monospaceTitle = monospaceTitle, monospaceDetail = true)
        }
    }
}

internal fun Host.matchesHost(term: String) =
    term.isEmpty() || label.contains(term, true) || endpoint.contains(term, true) ||
        username.contains(term, true) || address.contains(term, true)

/** A deleted host remains a filter in command history, never a connection target. */
internal data class HostChoice(val id: String, val label: String, val host: Host?) {
    constructor(host: Host) : this(host.id, host.label, host)
}

private val hostOrder = compareByDescending<HostChoice> { it.host?.favorite == true }
    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }.thenBy { it.id }

@Composable
internal fun ShellyHostRow(host: Host, modifier: Modifier = Modifier, showAvatar: Boolean = true,
    padding: PaddingValues = PaddingValues(horizontal = CardInset, vertical = 10.dp),
    trailing: @Composable () -> Unit = {}) {
    ShellyListRow(host.label, host.endpoint, modifier, padding, monospaceDetail = true,
        leading = if (!showAvatar) null else ({ OsAvatar(host.displayOs, RowIcon) }), trailing = trailing)
}

@Composable
internal fun ShellyHostPicker(
    hosts: List<Host>, selectedId: String?, onDismiss: () -> Unit,
    title: String = "Select a host", clear: (() -> Unit)? = null, onSelect: (Host) -> Unit,
) {
    ShellySheet(onDismiss) {
        HostChoices(hosts, selectedId, onDismiss, title, clear, onSelect)
    }
}

@Composable
internal fun HostChoices(
    hosts: List<Host>, selectedId: String?, dismiss: () -> Unit,
    title: String = "Select a host", clear: (() -> Unit)? = null, select: (Host) -> Unit,
) {
    val entries = remember(hosts) { hosts.map(::HostChoice) }
    HostChoiceList(entries, selectedId, dismiss, title, "None", clear) { entry ->
        entry.host?.let(select)
    }
}

@Composable
internal fun HostChoiceList(
    entries: List<HostChoice>, selectedId: String?, dismiss: () -> Unit, title: String,
    clearLabel: String, clear: (() -> Unit)?, select: (HostChoice) -> Unit,
) {
    val ordered = remember(entries) { entries.sortedWith(hostOrder) }
    ShellyPicker(title, "Search hosts", ordered, HostChoice::id, { entry, term ->
        entry.host?.matchesHost(term) ?: entry.label.contains(term, true)
    }, dismiss, emptyText = "No available hosts", noMatches = "No matching hosts", closeLabel = "Close host picker",
        group = { if (it.host?.favorite == true) "Pinned" else "Hosts" },
        firstRow = if (clear == null) null else ({
            ShellyListRow(clearLabel, null, Modifier.selectable(selectedId == null, role = Role.RadioButton, onClick = clear),
                trailing = { if (selectedId == null) SelectedMark() })
        })) { entry ->
        val active = entry.id == selectedId
        val modifier = Modifier.clip(ControlShape)
            .then(if (active) Modifier.background(ShellColors.AccentSurface) else Modifier)
            .selectable(active, role = Role.RadioButton) { select(entry) }
        val check: @Composable () -> Unit = { if (active) SelectedMark() }
        if (entry.host != null) ShellyHostRow(entry.host, modifier, trailing = check)
        else ShellyListRow(entry.label, "Removed host", modifier,
            leading = { IconTile(ShellIcons.Dns, ShellColors.TextLo, RowIcon) }, trailing = check)
    }
}

@Composable
private fun SelectedMark() = ShellIcon(ShellIcons.Check, null, Modifier.size(22.dp), ShellColors.Accent)

@Composable
internal fun HostSelector(
    hosts: List<Host>, active: Host?, enabled: Boolean = true, embedded: Boolean = false,
    refresh: (() -> Unit)? = null, clear: (() -> Unit)? = null, title: String = "Select a host",
    select: (Host) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (hosts.isEmpty() && clear == null) return
    val trigger: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val button = Modifier.weight(1f).clickable(enabled = enabled, onClickLabel = "Change host") { open = true }
            val arrow: @Composable () -> Unit = { ShellIcon(ShellIcons.ExpandMore, "Change host", tint = ShellColors.TextLo) }
            if (active != null) ShellyHostRow(active, button, trailing = arrow)
            else ShellyListRow(if (clear == null) title else "None", if (clear == null) "Choose a saved connection" else null,
                button, leading = { IconTile(ShellIcons.Dns, ShellColors.Sky, RowIcon) }, trailing = arrow)
            if (active != null && refresh != null) ShellyIconButton(refresh, enabled = enabled) {
                ShellIcon(ShellIcons.Refresh, "Refresh")
            }
        }
    }
    if (embedded) trigger() else SurfaceCard { trigger() }
    if (open && enabled) ShellyHostPicker(hosts, active?.id, { open = false }, title,
        clear = clear?.let { action -> { open = false; action() } }) {
        open = false
        select(it)
    }
}
