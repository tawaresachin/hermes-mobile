package com.hermes.mobile.ui.screens.settings

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime

/**
 * Client-side mirror of the gateway's accepted cron `schedule` strings
 * (src/hermes-agent cron/jobs.py parse_schedule), so obvious mistakes are
 * caught before POST /api/jobs. The server remains the authority.
 */
object JobScheduleValidator {
    private val duration = Regex("""^(\d*)\s*(m|min|mins|minute|minutes|h|hr|hrs|hour|hours|d|day|days)$""")
    private val cronField = Regex("""^[A-Za-z0-9*/,\-]+$""")
    private val clock = Regex("""^(\d{1,2})(?::(\d{2}))?(am|pm)?$""")
    private val days = setOf(
        "day", "daily", "everyday", "weekday", "weekdays", "weekend", "weekends",
        "sunday", "sun", "monday", "mon", "tuesday", "tue", "tues",
        "wednesday", "wed", "weds", "thursday", "thu", "thur", "thurs",
        "friday", "fri", "saturday", "sat",
    )
    private val fiveFieldRanges = listOf(0..59, 0..23, 1..31, 1..12, 0..7)
    private val sixFieldRanges = listOf(0..59, 0..59, 0..23, 1..31, 1..12, 0..7)

    /** Returns a user-facing error, or null when the schedule looks valid. */
    fun error(schedule: String): String? {
        val raw = schedule.trim()
        if (raw.isBlank()) return "Schedule is required"
        val s = raw.lowercase()

        if (s.startsWith("every ")) {
            val rest = s.removePrefix("every ").trim()
            if (naturalDayClockError(rest) == null) return null
            return durationError(rest)
        }
        if (naturalDayClockError(s) == null) return null

        // ISO timestamp: 2027-01-15T09:00:00+00:00 (or local date/time)
        if (raw.length >= 10 && raw[4] == '-' && raw[7] == '-') {
            val iso = runCatching { OffsetDateTime.parse(raw) }.isSuccess ||
                runCatching { LocalDateTime.parse(raw) }.isSuccess ||
                runCatching { LocalDate.parse(raw) }.isSuccess
            return if (iso) null else "Use an ISO timestamp like 2027-01-15T09:00:00+00:00"
        }

        // 5-field cron (optionally 6 with seconds), same field alphabet as the server.
        val parts = raw.split(Regex("""\s+"""))
        if (parts.size < 5 || parts.size > 6) {
            return "Use a 5-field cron (min hour day month weekday), an interval like 30m, or an ISO timestamp"
        }
        val ranges = if (parts.size == 6) sixFieldRanges else fiveFieldRanges
        parts.forEachIndexed { i, field ->
            if (!cronField.matches(field)) return "Cron field ${i + 1} has unsupported characters"
            if (!validateField(field, ranges[i])) return "Cron field ${i + 1} is out of range"
        }
        return null
    }

    private fun validateField(field: String, range: IntRange): Boolean {
        if (field.any { it.isLetter() }) return true
        return field.split(',').all { item ->
            val stepParts = item.split('/')
            if (stepParts.size > 2) return@all false
            val step = stepParts.getOrNull(1)?.let { it.toIntOrNull() ?: return@all false }
            if (step != null && step < 1) return@all false
            val base = stepParts[0]
            if (base == "*") return@all true
            val bounds = base.split('-')
            if (bounds.size > 2) return@all false
            bounds.all { b ->
                val n = b.toIntOrNull() ?: return@all false
                n in range
            }
        }
    }

    private fun naturalDayClockError(rest: String): String? {
        val tokens = rest.replace(",", " ").split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (tokens.size < 2) return "not a day+time schedule"
        val hasAt = tokens.any { it == "at" }
        val dayTokens = if (hasAt) tokens.takeWhile { it != "at" } else tokens.dropLast(1)
        val timeToken = if (hasAt) tokens.dropWhile { it != "at" }.getOrNull(1) ?: "" else tokens.last()
        if (dayTokens.isEmpty() || dayTokens.any { it !in days }) return "not a day+time schedule"
        return if (clockTime(timeToken) != null) null else "Invalid time '$timeToken' (try 9am, 14:30, noon)"
    }

    private fun clockTime(text: String): Int? {
        val t = text.trim().lowercase().replace(" ", "")
        if (t == "noon" || t == "midday") return 12 * 60
        if (t == "midnight") return 0
        val m = clock.matchEntire(t) ?: return null
        var hour = m.groupValues[1].toInt()
        val minute = m.groupValues[2].ifBlank { "0" }.toInt()
        val mer = m.groupValues[3]
        if (mer.isNotEmpty()) {
            if (hour !in 1..12) return null
            hour = hour % 12 + if (mer == "pm") 12 else 0
        }
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour * 60 + minute
    }

    private fun durationError(rest: String): String? {
        val m = duration.matchEntire(rest)
            ?: return "Invalid interval. Use 30m, 2h, 1d, or every weekday at 9am"
        val value = m.groupValues[1].ifBlank { "1" }.toIntOrNull()
            ?: return "Invalid interval amount"
        if (value <= 0) return "Interval must be at least 1"
        return null
    }
}
