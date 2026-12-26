package com.shelly.app.widget

import android.content.Context
import com.shelly.app.data.Host
import org.json.JSONObject

internal enum class HostScope(val label: String) { All("All hosts"), Pinned("Pinned hosts"), One("One host") }

/** Choices for one placed widget. [minutes] is 0 while automatic checks are off. */
internal data class WidgetConfig(val scope: HostScope = HostScope.All, val hostId: String? = null, val minutes: Int = 0) {
    companion object { val intervals = listOf(0, 30, 60) }
}

/** Widget choices hold only internal host IDs, never addresses or credentials. */
internal class WidgetStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("shelly_widgets", Context.MODE_PRIVATE)

    fun config(widget: Int): WidgetConfig {
        val json = prefs.getString("widget.$widget", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return WidgetConfig()
        return WidgetConfig(
            HostScope.entries.firstOrNull { it.name == json.optString("scope") } ?: HostScope.All,
            json.optString("host").ifEmpty { null },
            json.optInt("minutes").takeIf { it in WidgetConfig.intervals } ?: 0,
        )
    }

    fun save(widget: Int, config: WidgetConfig) = prefs.edit().putString("widget.$widget", JSONObject()
        .put("scope", config.scope.name).put("host", config.hostId.orEmpty()).put("minutes", config.minutes).toString()).apply()

    fun remove(widgets: IntArray) = prefs.edit().apply { widgets.forEach { remove("widget.$it") } }.apply()

    /** Hosts that currently have a background check, so removed ones can be canceled. */
    var scheduled: Set<String>
        get() = prefs.getStringSet("scheduled", null).orEmpty().toSet()
        set(value) = prefs.edit().putStringSet("scheduled", value).apply()
}

/** Pinned hosts first, then the most recently used. */
internal fun widgetHosts(hosts: List<Host>, config: WidgetConfig): List<Host> = when (config.scope) {
    HostScope.All -> hosts
    HostScope.Pinned -> hosts.filter { it.favorite }
    HostScope.One -> hosts.filter { it.id == config.hostId }
}.sortedWith(compareByDescending<Host> { it.favorite }.thenByDescending { it.lastConnectedAt }
    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }.thenBy { it.id })
