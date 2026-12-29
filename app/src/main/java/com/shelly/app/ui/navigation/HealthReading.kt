package com.shelly.app.ui.navigation

import androidx.compose.runtime.mutableStateMapOf
import java.util.Locale

/** Compiled once; monitor output is split on every refresh. */
internal val Whitespace = Regex("\\s+")

/** Sizes are in bytes. */
internal data class Capacity(val used: Long, val total: Long) {
    val percent get() = used * 100f / total
}

/** One Health reading. A value the server did not report stays null, so its row is left out. */
internal data class HealthReading(
    val hostname: String? = null,
    val system: String? = null,
    val architecture: String? = null,
    val uptime: Long? = null,
    val load: List<String> = emptyList(),
    val processes: Int? = null,
    val logicalCores: Int? = null,
    val physicalCores: Int? = null,
    val running: Int? = null,
    val failed: Int? = null,
    val memory: Capacity? = null,
    val disk: Capacity? = null,
) {
    val isEmpty get() = memory == null && disk == null && logicalCores == null && uptime == null
}

private const val Mebi = 1024L * 1024

private fun capacity(used: Long?, total: Long?, unit: Long) =
    if (used != null && total != null && total > 0 && used in 0..total) Capacity(used * unit, total * unit) else null

internal fun parseHealth(raw: String): HealthReading {
    val sections = mutableMapOf<String, MutableList<String>>()
    var current = mutableListOf<String>()
    for (line in raw.lineSequence()) {
        if (line.startsWith("· ")) current = sections.getOrPut(line.drop(2).trim()) { mutableListOf() }
        else if (line.isNotBlank()) current += line.trim()
    }
    fun lines(name: String) = sections[name].orEmpty()
    fun fields(line: String?) = line?.split(Whitespace).orEmpty()
    fun number(name: String) = lines(name).firstOrNull()?.toIntOrNull()?.takeIf { it > 0 }

    val host = lines("Host")
    val memory = fields(lines("Memory and swap").firstOrNull { it.startsWith("Mem:") })
    val disk = fields(lines("Root disk (KiB)").firstOrNull { it.endsWith(" /") })
    val load = fields(lines("Clock").getOrNull(1)).take(3)
    val services = fields(lines("Services running and failed").firstOrNull()).map { it.toIntOrNull() }
    val counts = counters(raw)
    return HealthReading(
        hostname = host.getOrNull(0),
        system = host.getOrNull(1),
        architecture = host.getOrNull(2),
        uptime = fields(lines("Clock").firstOrNull()).firstOrNull()?.toDoubleOrNull()?.toLong(),
        load = if (load.size == 3 && load.all { it.toFloatOrNull() != null }) load else emptyList(),
        processes = number("Process count"),
        logicalCores = counts.keys.count { it.startsWith("cpu") && it != "cpu" }.takeIf { it > 0 },
        physicalCores = number("Physical cores"),
        running = services.getOrNull(0),
        failed = services.getOrNull(1),
        memory = capacity(memory.getOrNull(2)?.toLongOrNull(), memory.getOrNull(1)?.toLongOrNull(), Mebi),
        disk = capacity(disk.getOrNull(2)?.toLongOrNull(), disk.getOrNull(1)?.toLongOrNull(), 1024),
    )
}

/** CPU and network compare two readings, so the first sample after connecting has neither. */
internal data class HealthSample(
    val time: Long,
    val cpu: Float? = null,
    val memory: Float? = null,
    val disk: Float? = null,
    val network: NetworkRate? = null,
)

/** Covers the chart, and the bars in the tiles at the slowest refresh. */
internal const val HistoryLimit = 15 * 60 * 1000L

/** Recent samples by host and endpoint. Kept until the app closes. */
internal val healthHistory = mutableStateMapOf<String, List<HealthSample>>()

/** Drops samples past the limit, and any from the future after the phone's clock moved back. */
internal fun List<HealthSample>.record(sample: HealthSample) =
    filter { it.time > sample.time - HistoryLimit && it.time < sample.time } + sample

internal data class ChartPoint(val time: Long, val value: Float)

/** Splits the line where Shelly was not reading, instead of drawing across the gap. */
internal fun List<ChartPoint>.runs(gap: Long): List<List<ChartPoint>> {
    val result = mutableListOf<MutableList<ChartPoint>>()
    for (point in this) {
        val last = result.lastOrNull()
        if (last == null || point.time - last.last().time > gap) result += mutableListOf(point) else last += point
    }
    return result
}

/** One decimal, without a trailing zero. */
internal fun Float.short(): String = String.format(Locale.ROOT, "%.1f", this).removeSuffix(".0")

/** Number and unit. Small units drop the decimal once they reach ten. */
internal fun sizeParts(bytes: Long, precise: Boolean = false): Pair<String, String> {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    val number = if (unit == 0 || (!precise && unit < 3 && value >= 10)) String.format(Locale.ROOT, "%.0f", value) else value.toFloat().short()
    return number to units[unit]
}

internal fun shortSize(bytes: Long) = sizeParts(bytes).let { (number, unit) -> "$number $unit" }

internal fun uptimeText(seconds: Long): String {
    val days = seconds / 86_400
    val hours = seconds / 3_600 % 24
    val minutes = seconds / 60 % 60
    return when {
        days > 0 -> "${days}d ${hours}h ${minutes}m"
        hours > 0 -> "${hours}h ${minutes}m"
        else -> "${minutes}m"
    }
}
