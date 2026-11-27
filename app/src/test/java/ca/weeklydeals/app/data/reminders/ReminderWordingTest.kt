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

    private val neutral = "Reminder: you have something scheduled tomorrow"

    @Test fun disguisedByDefault() {
        val text = ReminderWording.text(7, companion = false, companionText = neutral)
        assertTrue(text in ReminderWording.disguised)
    }

    @Test fun companionModeShowsOnlyTheNeutralLine() {
        assertEquals(neutral, ReminderWording.text(7, companion = true, companionText = neutral))
    }

    @Test fun negativeIdsStillPickAPhrase() {
        assertTrue(ReminderWording.text(-5, companion = false, companionText = neutral) in ReminderWording.disguised)
    }

    @Test fun wordingApiHasNoLabelParameter() {
        // The real label must never reach the notification or the PendingIntent.
        val m = ReminderWording::class.java.methods.first { it.name == "text" }
        assertEquals(listOf(Long::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, String::class.java), m.parameterTypes.toList())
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
