package ca.weeklydeals.app.data.reminders

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #99 + #102: court dates schedule a disguised reminder at 9:00 the day before. */
class CourtDateRemindersTest {
    private val zone = ZoneId.of("America/Edmonton")
    private fun at(d: Int, h: Int) = LocalDateTime.of(2026, 12, d, h, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun remindsTheDayBeforeAtNine() =
        assertEquals(at(9, 9), CourtDateReminders.remindAt(LocalDate.of(2026, 12, 10), at(1, 12), zone))

    @Test fun pastCourtDatesAreNotScheduled() =
        assertNull(CourtDateReminders.remindAt(LocalDate.of(2026, 12, 1), at(5, 12), zone))

    @Test fun idsAreStableAndDistinct() {
        assertEquals(CourtDateReminders.reminderId("abc"), CourtDateReminders.reminderId("abc"))
        assertNotEquals(CourtDateReminders.reminderId("abc"), CourtDateReminders.reminderId("abd"))
        assertTrue(CourtDateReminders.reminderId("x") >= 7_000_000_000L)
    }

    @Test fun eraseCancelsEveryCourtDateReminder() {
        val state = ca.weeklydeals.app.data.chapter.ChapterState(courtDates = listOf(
            ca.weeklydeals.app.data.chapter.CourtDateItem("a", "2026-12-10", "x"),
            ca.weeklydeals.app.data.chapter.CourtDateItem("b", "2026-12-11", "y"),
        ))
        assertEquals(listOf(CourtDateReminders.reminderId("a"), CourtDateReminders.reminderId("b")), CourtDateReminders.idsToCancel(state))
        assertTrue(CourtDateReminders.idsToCancel(ca.weeklydeals.app.data.chapter.ChapterState()).isEmpty())
    }
}
