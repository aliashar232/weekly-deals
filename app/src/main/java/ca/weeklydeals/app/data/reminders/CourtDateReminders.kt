package ca.weeklydeals.app.data.reminders

import java.time.LocalDate
import java.time.ZoneId

/**
 * Court dates in Next Chapter (#99) get a private reminder (#102) at 9:00 the day before.
 * The notification is disguised unless companion mode is on when it fires.
 */
object CourtDateReminders {
    /** Court dates are treated as 9:00 local time for scheduling. */
    fun eventMillis(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long =
        date.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

    /** Stable alarm id for a court date's text id, kept away from other reminder ids. */
    fun reminderId(courtDateId: String): Long = 7_000_000_000L + (courtDateId.hashCode().toLong() and 0x7fffffffL)

    /** When to remind, or null for a date that has passed. */
    fun remindAt(date: LocalDate, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long? =
        ReminderWording.dayBeforeAtNine(eventMillis(date, zone), nowMillis, zone)

    /** Alarm ids of every court-date reminder in [state]; cancelled before the state is wiped. */
    fun idsToCancel(state: ca.weeklydeals.app.data.chapter.ChapterState): List<Long> =
        state.courtDates.map { reminderId(it.id) }.distinct()
}
