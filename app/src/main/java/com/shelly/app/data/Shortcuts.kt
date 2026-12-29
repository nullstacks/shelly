package com.shelly.app.data

import org.json.JSONArray
import org.json.JSONObject

internal enum class KeyArea(val title: String) {
    Bar("Shortcut bar"),
    Pinned("Pinned keys"),
    Menu("More keys"),
    Available("Available"),
}

internal enum class KeyKind(val title: String) {
    BuiltIn("Built-in"),
    Combo("Key combo"),
    Special("Special key"),
    Insert("Insert text"),
    Snippet("Snippet"),
    Action("Action"),
}

/** Terminal actions that can sit beside ordinary keys. The first three are pinned by default. */
internal enum class KeyAction(val title: String) {
    Lock("Lock keyboard"),
    Upload("Upload file"),
    Keyboard("Keyboard"),
    Paste("Paste"),
    Find("Find output"),
    Snippets("Snippets"),
    Assistant("AI Assistant"),
}

internal const val PinnedLimit = 4
private val defaultPins = listOf(KeyAction.Lock, KeyAction.Upload, KeyAction.Keyboard)
private val actionKeys = KeyAction.entries.map {
    Shortcut("action:${it.name}", it.title, KeyKind.Action, it.name,
        if (it in defaultPins) KeyArea.Pinned else KeyArea.Available)
}

internal enum class KeySymbol {
    None,
    Bolt,
    Code,
    Star,
    Terminal,
}

internal enum class KeyAccent {
    Default,
    Sky,
    Mint,
    Amber,
}

internal val defaultBar = listOf("Tab", "Ctrl", "←", "↑", "↓", "→")
internal val specialKeys =
    (1..12).map { "F$it" } + listOf("Esc", "Home", "End", "PgUp", "PgDn", "Tab", "←", "↑", "↓", "→")

/** Agents switch modes with it. It is offered only for new shortcuts, because every saved layout lists the built-in keys. */
internal const val ShiftTab = "Shift+Tab"
internal val shortcutKeys = specialKeys + ShiftTab
internal val builtInKeys =
    (defaultBar +
            specialKeys.take(13) +
            "Alt" +
            specialKeys.drop(13) +
            listOf("|", "~", "/", "-", "_", "\\"))
        .distinct()

private fun String.singleLineValue() =
    isNotBlank() && none { it.isISOControl() || it == '\u2028' || it == '\u2029' }

internal data class Shortcut(
    val id: String,
    val label: String,
    val kind: KeyKind,
    val value: String,
    val area: KeyArea,
    val symbol: KeySymbol = KeySymbol.None,
    val accent: KeyAccent = KeyAccent.Default,
) {
    val action get() = if (kind == KeyKind.Action) KeyAction.entries.find { it.name == value } else null
    val forAgents get() = kind != KeyKind.Action || action in agentActions

    fun valid(): Boolean {
        if (!label.singleLineValue() || label.length > 18 || !value.singleLineValue()) return false
        if (kind == KeyKind.BuiltIn)
            return id == "key:$label" && value == label && label in builtInKeys
        if (kind == KeyKind.Action)
            return action?.let { id == "action:$value" && label == it.title } == true
        if (!id.startsWith("custom:") || id.length !in 8..80) return false
        return when (kind) {
            KeyKind.Combo -> value.matches(Regex("(Ctrl|Alt)\\+[A-Z]"))
            KeyKind.Special -> value in shortcutKeys
            KeyKind.Insert -> value.length <= 512
            KeyKind.Snippet -> value.length <= 256
            else -> false
        }
    }
}

internal data class ShortcutLayout(val items: List<Shortcut>) {
    init {
        require(items.map { it.id }.distinct().size == items.size && items.all { it.valid() })
        require(items.count { it.kind == KeyKind.BuiltIn } == builtInKeys.size)
        require(items.count { it.kind == KeyKind.Action } == KeyAction.entries.size)
        require(items.count { it.area == KeyArea.Pinned } <= PinnedLimit)
    }

    fun inArea(area: KeyArea) = items.filter { it.area == area }

    fun fits(item: Shortcut, area: KeyArea) =
        area != KeyArea.Pinned || inArea(area).count { it.id != item.id } < PinnedLimit

    // Index refers to the destination after removing the moving key.
    fun place(item: Shortcut, area: KeyArea, index: Int = Int.MAX_VALUE): ShortcutLayout {
        val rest = items.filterNot { it.id == item.id }
        return ShortcutLayout(
            KeyArea.entries.flatMap { section ->
                val row = rest.filter { it.area == section }.toMutableList()
                if (section == area) row.add(index.coerceIn(0, row.size), item.copy(area = area))
                row
            }
        )
    }

    fun reset() =
        ShortcutLayout(
            defaults().items +
                items
                    .filter { it.id.startsWith("custom:") }
                    .map { it.copy(area = KeyArea.Available) }
        )

    /** Moves what only a shell can do out of the way, so that it takes up no pinned place. */
    fun forAgents() = ShortcutLayout(
        items.map { if (it.forAgents) it else it.copy(area = KeyArea.Available) }.sortedWith(compareBy({ it.area }, { !it.forAgents })))

    fun encode(): String {
        val rows = JSONArray()
        items.forEach { k ->
            rows.put(
                JSONObject()
                    .put("id", k.id)
                    .put("label", k.label)
                    .put("kind", k.kind.name)
                    .put("value", k.value)
                    .put("area", k.area.name)
                    .put("symbol", k.symbol.name)
                    .put("accent", k.accent.name)
            )
        }
        return JSONObject().put("version", 2).put("items", rows).toString()
    }

    companion object {
        fun defaults(): ShortcutLayout {
            return ShortcutLayout(
                ((defaultBar + (builtInKeys - defaultBar.toSet())).map { key ->
                    Shortcut(
                        "key:$key",
                        key,
                        KeyKind.BuiltIn,
                        key,
                        if (key in defaultBar) KeyArea.Bar else KeyArea.Menu,
                    )
                } + actionKeys).sortedBy { it.area }
            )
        }

        fun decode(text: String): ShortcutLayout {
            val root = JSONObject(text)
            val version = root.getInt("version")
            require(version in 1..2)
            val rows = root.getJSONArray("items")
            val saved =
                List(rows.length()) { index ->
                    val o = rows.getJSONObject(index)
                    Shortcut(
                        o.getString("id"),
                        o.getString("label"),
                        KeyKind.valueOf(o.getString("kind")),
                        o.getString("value"),
                        KeyArea.valueOf(o.getString("area")),
                        KeySymbol.valueOf(o.getString("symbol")),
                        KeyAccent.valueOf(o.getString("accent")),
                    )
                }
            // Version 1 had fixed buttons at the end of the bar instead of pinned actions.
            return ShortcutLayout(if (version == 1) (saved + actionKeys).sortedBy { it.area } else saved)
        }
    }
}

internal const val ShortcutNote = "keys.layout"
internal const val AgentShortcutNote = "keys.agents"

/** The actions that an agent's terminal has. The others belong to shells. */
internal val agentActions = setOf(KeyAction.Keyboard, KeyAction.Paste)

internal fun LocalShellStore.shortcuts(): ShortcutLayout {
    val text = note(ShortcutNote)
    return if (text.isEmpty()) ShortcutLayout.defaults()
    else ShortcutLayout.decode(text)
}

/** Agents use the shell's keys until they get their own. */
internal fun LocalShellStore.agentShortcuts(): ShortcutLayout {
    val text = note(AgentShortcutNote)
    return (if (text.isEmpty()) shortcuts() else ShortcutLayout.decode(text)).forAgents()
}
