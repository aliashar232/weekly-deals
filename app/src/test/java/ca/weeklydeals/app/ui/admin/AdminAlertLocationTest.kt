package ca.weeklydeals.app.ui.admin

import ca.weeklydeals.app.data.admin.AlertEntry
import ca.weeklydeals.app.data.location.LocationReading
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The admin alert card shows a position's age when it was taken well before the alert (3.1.1). */
class AdminAlertLocationTest {

    private fun alert(createdAt: Long) = AlertEntry("alert-1", "survivor-1", "active", null, createdAt)
    private fun at(recordedAt: Long) = LocationReading(53.5, -113.5, 10.0, recordedAt)

    @Test
    fun `a last known fix from minutes before the alert is older than the alert`() {
        assertTrue(isOlderThanAlert(at(NOW - 10 * MINUTE), alert(NOW)))
    }

    @Test
    fun `a fresh fix stamped with the alert time, or within a minute, is not`() {
        assertFalse(isOlderThanAlert(at(NOW), alert(NOW)))
        assertFalse(isOlderThanAlert(at(NOW - MINUTE), alert(NOW)))
    }

    @Test
    fun `a position without a time is not shown as old`() {
        assertFalse(isOlderThanAlert(at(0L), alert(NOW)))
    }

    private companion object {
        const val MINUTE = 60_000L
        const val NOW = 1_800_000_000_000L
    }
}
