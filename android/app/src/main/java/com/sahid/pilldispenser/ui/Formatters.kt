package com.sahid.pilldispenser.ui

import com.sahid.pilldispenser.data.NextDose
import com.sahid.pilldispenser.data.Schedule
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
private val dateFormat = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
private val eventFormat = DateTimeFormatter.ofPattern("MMM d · HH:mm", Locale.getDefault())

fun parseDispenserTime(value: String): LocalDateTime? =
    runCatching { LocalDateTime.parse(value) }.getOrNull()

fun clockLabel(value: String?): String =
    parseDispenserTime(value.orEmpty())?.format(clockFormat) ?: "—"

fun dateLabel(value: String?): String =
    parseDispenserTime(value.orEmpty())?.format(dateFormat) ?: "Time not set"

fun eventTimeLabel(value: String): String =
    parseDispenserTime(value)?.format(eventFormat) ?: "Time not set"

fun nextDoseLabel(next: NextDose, now: LocalDateTime): String {
    val date = next.at.toLocalDate()
    val prefix = when (date) {
        now.toLocalDate() -> "Today"
        now.toLocalDate().plusDays(1) -> "Tomorrow"
        else -> date.format(dateFormat)
    }
    return "$prefix · ${next.at.format(clockFormat)}"
}

fun relativeDoseLabel(next: NextDose, now: LocalDateTime): String {
    val minutes = Duration.between(now, next.at).toMinutes()
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "in ${minutes}m"
        minutes < 24 * 60 -> "in ${minutes / 60}h ${minutes % 60}m"
        else -> {
            val days = minutes / (24 * 60)
            "in $days day${if (days == 1L) "" else "s"}"
        }
    }
}

fun Schedule.daySummary(): String = when (daysMask and 0x7F) {
    0x7F -> "Every day"
    0b0111110 -> "Weekdays"
    0b1000001 -> "Weekends"
    else -> listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        .filterIndexed { index, _ -> daysMask and (1 shl index) != 0 }
        .joinToString(", ")
}

fun todayLabel(now: LocalDate = LocalDate.now()): String =
    now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault()))
