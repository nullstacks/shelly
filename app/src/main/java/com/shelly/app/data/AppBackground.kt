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

    /** Gradients fill the screen, so only repeating patterns have an adjustable size. */
    val patterned get() = this == DottedGrid || this == TopographicLines || this == CircuitPattern
}

/** Original keeps the fixed artwork colors, including for settings saved before this choice existed. */
enum class BackgroundColor(val id: String, val label: String) {
    Theme("theme", "Match theme"),
    Original("original", "Original"),
    Blue("blue", "Blue"),
    Violet("violet", "Violet"),
    Sky("sky", "Sky"),
    Mint("mint", "Mint"),
    Peach("peach", "Peach"),
    Rose("rose", "Rose");

    companion object {
        fun from(id: String) = entries.firstOrNull { it.id == id } ?: Original
    }
}

enum class PatternSize(val id: String, val label: String, val scale: Float) {
    Small("small", "Small", .7f),
    Medium("medium", "Medium", 1f),
    Large("large", "Large", 1.5f);

    companion object {
        fun from(id: String) = entries.firstOrNull { it.id == id } ?: Medium
    }
}
