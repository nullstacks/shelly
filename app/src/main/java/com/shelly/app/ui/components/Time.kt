package com.shelly.app.ui.components

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val clock = DateTimeFormatter.ofPattern("HH:mm")
private val dayAndClock = DateTimeFormatter.ofPattern("MMM d, HH:mm")
private val fullDate = DateTimeFormatter.ofPattern("MMM d, yyyy")
private val weekdayDay = DateTimeFormatter.ofPattern("EEEE, MMM d")
private val monthDayYear = DateTimeFormatter.ofPattern("MMM d, yyyy")

/** "Today, 14:02", "Yesterday, 09:15", "Nov 25, 18:40", or "Nov 25, 2025" for older years. */
fun historyTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val time = Instant.ofEpochMilli(epochMillis).atZone(zone)
    val today = LocalDate.now(zone)
    return when (time.toLocalDate()) {
        today -> "Today, ${time.format(clock)}"
        today.minusDays(1) -> "Yesterday, ${time.format(clock)}"
        else -> if (time.year == today.year) time.format(dayAndClock) else time.format(fullDate)
    }
}

/** Heading for a day of history: "Today", "Yesterday", or a date. */
fun historyDay(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val day = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(if (day.year == today.year) weekdayDay else monthDayYear)
    }
}
