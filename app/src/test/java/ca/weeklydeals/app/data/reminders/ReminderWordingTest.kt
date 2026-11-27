package ca.weeklydeals.app.data.reminders

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Story #102: reminders never reveal the real label unless companion mode is on when they fire. */
class ReminderWordingTest {
    private val zone = ZoneId.of("America/Edmonton")
    private fun at(y: Int, m: Int, d: Int, h: Int) = LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun disguisedByDefault() {
        val text = ReminderWording.text(7, "Court: protection order hearing", companion = false)
        assertTrue(text in ReminderWording.disguised)
        assertFalse(text.contains("Court"))
    }

    @Test fun realLabelOnlyInCompanionMode() {
        assertEquals("Court: protection order hearing", ReminderWording.text(7, " Court: protection order hearing ", companion = true))
    }

    @Test fun companionWithoutLabelStaysNeutral() {
        assertTrue(ReminderWording.text(3, null, companion = true) in ReminderWording.disguised)
        assertTrue(ReminderWording.text(3, "  ", companion = true) in ReminderWording.disguised)
    }

    @Test fun negativeIdsStillPickAPhrase() {
        assertTrue(ReminderWording.text(-5, null, companion = false) in ReminderWording.disguised)
    }

    @Test fun longLabelsAreCut() {
        assertEquals(ReminderWording.MAX_LABEL, ReminderWording.text(1, "x".repeat(200), companion = true).length)
    }

    @Test fun remindsAtNineTheDayBefore() {
        val event = at(2026, 12, 10, 14)
        assertEquals(at(2026, 12, 9, 9), ReminderWording.dayBeforeAtNine(event, at(2026, 12, 1, 12), zone))
    }

    @Test fun lateSchedulingRemindsInAMinute() {
        val now = at(2026, 12, 9, 20)
        assertEquals(now + 60_000L, ReminderWording.dayBeforeAtNine(at(2026, 12, 10, 14), now, zone))
    }

    @Test fun pastEventsAreNotScheduled() {
        assertNull(ReminderWording.dayBeforeAtNine(at(2026, 12, 1, 9), at(2026, 12, 2, 9), zone))
    }
}
