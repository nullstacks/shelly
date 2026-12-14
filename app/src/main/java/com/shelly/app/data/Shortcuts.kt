package com.shelly.app.data

import org.json.JSONArray
import org.json.JSONObject

internal enum class KeyArea(val title: String) {
    Bar("Shortcut bar"),
    Menu("More keys"),
    Available("Available"),
}

internal enum class KeyKind(val title: String) {
    BuiltIn("Built-in"),
    Combo("Key combo"),
    Special("Special key"),
    Insert("Insert text"),
    Snippet("Snippet"),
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
    fun valid(): Boolean {
        if (!label.singleLineValue() || label.length > 18 || !value.singleLineValue()) return false
        if (kind == KeyKind.BuiltIn)
            return id == "key:$label" && value == label && label in builtInKeys
        if (!id.startsWith("custom:") || id.length !in 8..80) return false
        return when (kind) {
            KeyKind.Combo -> value.matches(Regex("(Ctrl|Alt)\\+[A-Z]"))
            KeyKind.Special -> value in specialKeys
            KeyKind.Insert -> value.length <= 512
            KeyKind.Snippet -> value.length <= 256
        }
    }
}

internal data class ShortcutLayout(val items: List<Shortcut>) {
    init {
        require(items.map { it.id }.distinct().size == items.size && items.all { it.valid() })
        require(items.count { it.kind == KeyKind.BuiltIn } == builtInKeys.size)
    }

    fun inArea(area: KeyArea) = items.filter { it.area == area }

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
                    .filter { it.kind != KeyKind.BuiltIn }
                    .map { it.copy(area = KeyArea.Available) }
        )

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
        return JSONObject().put("version", 1).put("items", rows).toString()
    }

    companion object {
        fun defaults(legacy: String = ""): ShortcutLayout {
            val bar =
                legacy.split(" ").filter { it in builtInKeys }.distinct().ifEmpty { defaultBar }
            return ShortcutLayout(
                (bar + (builtInKeys - bar.toSet())).map { key ->
                    Shortcut(
                        "key:$key",
                        key,
                        KeyKind.BuiltIn,
                        key,
                        if (key in bar) KeyArea.Bar else KeyArea.Menu,
                    )
                }
            )
        }

        fun decode(text: String): ShortcutLayout {
            val root = JSONObject(text)
            require(root.getInt("version") == 1)
            val rows = root.getJSONArray("items")
            return ShortcutLayout(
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
            )
        }
    }
}

internal const val ShortcutNote = "keys.layout"

internal fun LocalShellStore.shortcuts(): ShortcutLayout {
    val text = note(ShortcutNote)
    return if (text.isEmpty()) ShortcutLayout.defaults(note("keys"))
    else ShortcutLayout.decode(text)
}
