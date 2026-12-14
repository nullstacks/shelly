package com.shelly.app.data

/** Stable preference IDs keep backups independent of the labels in Settings. */
enum class AppBackground(val id: String, val label: String) {
    Default("default", "Default"),
    AmbientMesh("mesh", "Ambient mesh"),
    AuroraGlow("aurora", "Aurora glow"),
    DottedGrid("dots", "Dotted grid"),
    TopographicLines("contours", "Topographic lines"),
    CircuitPattern("circuit", "Circuit pattern");

    companion object {
        const val InitialIntensity = 75
        fun from(id: String) = entries.firstOrNull { it.id == id } ?: Default
    }
}
