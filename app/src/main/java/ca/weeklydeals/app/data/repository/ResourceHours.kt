package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.entity.ResourceEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

enum class Availability { OPEN, CLOSED, UNKNOWN }

/** ISO weekdays, Monday = 1. Times are Edmonton local time, e.g. "1-5 08:15-16:15". */
object ResourceHours {
    private val edmonton = ZoneId.of("America/Edmonton")
    private val pattern = Regex("([1-7])(?:-([1-7]))? ([0-9]{2}:[0-9]{2})-([0-9]{2}:[0-9]{2})")
    data class Period(val days: IntRange, val start: LocalTime, val end: LocalTime)

    fun parse(value: String?): List<Period>? {
        if (value.isNullOrBlank() || value.length > 512) return null
        return value.split(';').map { item ->
            val match = pattern.matchEntire(item.trim()) ?: return null
            val first = match.groupValues[1].toInt()
            val last = match.groupValues[2].toIntOrNull() ?: first
            val start = runCatching { LocalTime.parse(match.groupValues[3]) }.getOrNull() ?: return null
            val end = runCatching { LocalTime.parse(match.groupValues[4]) }.getOrNull() ?: return null
            if (first > last || start == end) return null
            Period(first..last, start, end)
        }
    }

    fun status(resource: ResourceEntity, now: Instant): Availability {
        if (resource.open24h) return Availability.OPEN
        val hours = parse(resource.weeklyHours) ?: return Availability.UNKNOWN
        val local = now.atZone(edmonton)
        val day = local.dayOfWeek.value
        val yesterday = local.dayOfWeek.minus(1).value
        val time = local.toLocalTime()
        return if (hours.any {
            if (it.end > it.start) day in it.days && time >= it.start && time < it.end
            else (day in it.days && time >= it.start) || (yesterday in it.days && time < it.end)
        }) Availability.OPEN else Availability.CLOSED
    }

    fun display(value: String?): List<String> = parse(value).orEmpty().map {
        fun day(n: Int) = DayOfWeek.of(n).getDisplayName(TextStyle.SHORT, Locale.getDefault())
        val days = if (it.days.first == it.days.last) day(it.days.first)
            else "${day(it.days.first)}–${day(it.days.last)}"
        "$days ${it.start}–${it.end}"
    }
}
