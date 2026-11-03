package ca.weeklydeals.app.ui.trusted

import ca.weeklydeals.app.data.notifications.CoverNotificationWording
import ca.weeklydeals.app.data.notifications.CoverNotifier
import ca.weeklydeals.app.data.trusted.TrustedAlertLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AlertLocationFormatTest {

    @Test
    fun `coordinates show five decimals and the rounded accuracy`() {
        val location = TrustedAlertLocation(53.5461, -113.4938, 12.6, lastShared = false, recordedAt = null)
        assertEquals("53.54610, -113.49380 (±13 m)", alertCoordinates(location))
    }

    @Test
    fun `an unknown accuracy is left out`() {
        val location = TrustedAlertLocation(1.0, 2.0, 0.0, lastShared = true, recordedAt = 1L)
        assertEquals("1.00000, 2.00000", alertCoordinates(location))
    }

    @Test
    fun `a raised alert has its own notification, so a new message cannot replace it`() {
        assertNotEquals(
            CoverNotifier.notificationId(CoverNotificationWording.NEW_MESSAGE),
            CoverNotifier.notificationId(CoverNotificationWording.ALERT_RAISED),
        )
    }

    @Test
    fun `a cancellation replaces the raised-alert notification`() {
        assertEquals(
            CoverNotifier.notificationId(CoverNotificationWording.ALERT_RAISED),
            CoverNotifier.notificationId(CoverNotificationWording.ALERT_CANCELLED),
        )
    }
}
