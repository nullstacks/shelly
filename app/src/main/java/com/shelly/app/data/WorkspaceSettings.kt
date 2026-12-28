package com.shelly.app.data

import org.json.JSONArray
import org.json.JSONObject

/** Persisted identifiers. Missing features are visible, including on upgrades. */
enum class Feature {
    Sessions, Monitor, Library, SessionCount, Automation, Tunnels, RecentConnections,
    HomeHosts, HomeFiles, HomeSnippets, HomeHistory, TerminalFiles, TerminalNewTab,
    Tmux, Containers, Agents,
}

enum class ConnectionBarPosition { Top, Bottom }

data class WorkspaceSettings(
    val hidden: Set<Feature> = emptySet(),
    val refreshSeconds: Int = 5,
    val startPaused: Boolean = false,
    val readOnlyMonitor: Boolean = false,
    val parallel: Boolean = true,
    val stopOnError: Boolean = true,
    val timeoutSeconds: Int = 30,
    val tunnelType: String = "Local",
    val confirmTunnel: Boolean = false,
    val sessionPreviews: Boolean = true,
    val connectionBarPosition: ConnectionBarPosition = ConnectionBarPosition.Top,
    /** Opt-in: show the on-device Alpine Linux terminal. */
    val localLinux: Boolean = false,
) {
    fun shows(feature: Feature) = feature !in hidden

    fun withVisibility(feature: Feature, show: Boolean) =
        copy(hidden = if (show) hidden - feature else hidden + feature)

    internal fun encode(): JSONObject = JSONObject()
        .put("hidden", JSONArray(hidden.map { it.name }))
        .put("refreshSeconds", refreshSeconds)
        .put("startPaused", startPaused)
        .put("readOnlyMonitor", readOnlyMonitor)
        .put("parallel", parallel)
        .put("stopOnError", stopOnError)
        .put("timeoutSeconds", timeoutSeconds)
        .put("tunnelType", tunnelType)
        .put("confirmTunnel", confirmTunnel)
        .put("sessionPreviews", sessionPreviews)
        .put("connectionBar", connectionBarPosition.name)
        .put("localLinux", localLinux)

    companion object {
        val intervals = listOf(5, 15, 30)
        val tunnelTypes = listOf("Local", "Remote", "SOCKS")
        val timeouts = listOf(10, 30, 60, 120, 300)

        internal fun decode(json: JSONObject?): WorkspaceSettings {
            if (json == null) return WorkspaceSettings()
            val array = json.optJSONArray("hidden")
            val names = if (array == null) emptySet() else
                (0 until array.length()).mapTo(mutableSetOf()) { array.optString(it) }
            return WorkspaceSettings(
                hidden = Feature.entries.filterTo(mutableSetOf()) { it.name in names },
                refreshSeconds = json.optInt("refreshSeconds").takeIf { it in intervals } ?: 5,
                startPaused = json.optBoolean("startPaused"),
                readOnlyMonitor = json.optBoolean("readOnlyMonitor"),
                parallel = json.optBoolean("parallel", true),
                stopOnError = json.optBoolean("stopOnError", true),
                timeoutSeconds = json.optInt("timeoutSeconds").takeIf { it in timeouts } ?: 30,
                tunnelType = json.optString("tunnelType").takeIf { it in tunnelTypes } ?: "Local",
                confirmTunnel = json.optBoolean("confirmTunnel"),
                sessionPreviews = json.optBoolean("sessionPreviews", true),
                connectionBarPosition = ConnectionBarPosition.entries.firstOrNull {
                    it.name == json.optString("connectionBar")
                } ?: ConnectionBarPosition.Top,
                localLinux = json.optBoolean("localLinux"),
            )
        }
    }
}
