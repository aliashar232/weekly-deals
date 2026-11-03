package ca.weeklydeals.app.data.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoverNotificationWordingTest {

    @Test
    fun `a new message reads as a new deal`() {
        assertEquals("New deal found!", CoverNotificationWording.textFor("new_message"))
    }

    @Test
    fun `an acknowledged alert reads as a list update`() {
        assertEquals("Your list was updated", CoverNotificationWording.textFor("alert_acknowledged"))
    }

    @Test
    fun `a raised alert reads as a price drop`() {
        assertEquals("Price drop on your list", CoverNotificationWording.textFor("alert_raised"))
    }

    @Test
    fun `a cancelled alert reads as an ended deal`() {
        assertEquals("That deal has ended", CoverNotificationWording.textFor("alert_cancelled"))
    }

    @Test
    fun `unknown or missing types show nothing`() {
        assertNull(CoverNotificationWording.textFor(null))
        assertNull(CoverNotificationWording.textFor(""))
        assertNull(CoverNotificationWording.textFor("sos"))
        assertNull(CoverNotificationWording.textFor("New message from Alex"))
    }

    @Test
    fun `no cover text mentions safety, messages or alerts`() {
        val forbidden = listOf(
            "safe", "sos", "alert", "message", "help", "contact", "trusted", "location",
            "sound", "emergency", "cancel",
        )
        val pushTexts = listOf(
            CoverNotificationWording.NEW_MESSAGE,
            CoverNotificationWording.ALERT_ACKNOWLEDGED,
            CoverNotificationWording.ALERT_RAISED,
            CoverNotificationWording.ALERT_CANCELLED,
        )
            .mapNotNull(CoverNotificationWording::textFor)
        val countdownTexts = listOf(
            CoverNotificationWording.SOUND_ALERT_COUNTDOWN,
            CoverNotificationWording.SOUND_ALERT_CANCEL,
        )
        (pushTexts + countdownTexts)
            .forEach { text ->
                forbidden.forEach { word -> assert(!text.lowercase().contains(word)) { "\"$text\" contains \"$word\"" } }
            }
    }
}
