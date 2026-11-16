package ca.weeklydeals.app.data.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CoverNotificationWordingTest {

    private val allTypes = listOf(
        CoverNotificationWording.NEW_MESSAGE,
        CoverNotificationWording.ALERT_ACKNOWLEDGED,
        CoverNotificationWording.ALERT_RAISED,
        CoverNotificationWording.ALERT_CANCELLED,
    )

    @Test
    fun `each type starts with the design doc wording`() {
        assertEquals("New deal found!", CoverNotificationWording.variantsFor("new_message").first())
        assertEquals("Your list was updated", CoverNotificationWording.variantsFor("alert_acknowledged").first())
        assertEquals("Price drop on your list", CoverNotificationWording.variantsFor("alert_raised").first())
        assertEquals("That deal has ended", CoverNotificationWording.variantsFor("alert_cancelled").first())
    }

    @Test
    fun `what the survivor sees rotates through several phrases`() {
        listOf(CoverNotificationWording.NEW_MESSAGE, CoverNotificationWording.ALERT_ACKNOWLEDGED).forEach { type ->
            val variants = CoverNotificationWording.variantsFor(type)
            assertTrue("$type has too few phrases", variants.size >= 4)
            assertEquals("$type repeats a phrase", variants.size, variants.toSet().size)
            val seen = (1..200).mapNotNull { CoverNotificationWording.textFor(type, random = Random(it)) }.toSet()
            assertEquals("$type never shows some phrases", variants.toSet(), seen)
        }
    }

    @Test
    fun `a message and an acknowledgement never share a phrase`() {
        val messages = CoverNotificationWording.variantsFor(CoverNotificationWording.NEW_MESSAGE).toSet()
        val acknowledgements = CoverNotificationWording.variantsFor(CoverNotificationWording.ALERT_ACKNOWLEDGED)
        assertTrue(acknowledgements.none { it in messages })
    }

    @Test
    fun `the trusted person's alert texts stay fixed so an SOS is recognised at a glance`() {
        repeat(20) { seed ->
            assertEquals(
                "Price drop on your list",
                CoverNotificationWording.textFor(CoverNotificationWording.ALERT_RAISED, random = Random(seed)),
            )
            assertEquals(
                "That deal has ended",
                CoverNotificationWording.textFor(CoverNotificationWording.ALERT_CANCELLED, random = Random(seed)),
            )
        }
    }

    @Test
    fun `the previous phrase is never picked again straight away`() {
        val type = CoverNotificationWording.NEW_MESSAGE
        repeat(200) { seed ->
            val random = Random(seed)
            var previous: String? = null
            repeat(10) {
                val next = CoverNotificationWording.textFor(type, previous, random)
                assertNotEquals(previous, next)
                previous = next
            }
        }
    }

    @Test
    fun `a single-phrase type still shows its phrase after itself`() {
        assertEquals(
            "That deal has ended",
            CoverNotificationWording.textFor(CoverNotificationWording.ALERT_CANCELLED, previous = "That deal has ended"),
        )
    }

    @Test
    fun `unknown or missing types show nothing`() {
        assertNull(CoverNotificationWording.textFor(null))
        assertNull(CoverNotificationWording.textFor(""))
        assertNull(CoverNotificationWording.textFor("sos"))
        assertNull(CoverNotificationWording.textFor("New message from Alex"))
        assertTrue(CoverNotificationWording.variantsFor("sos").isEmpty())
    }

    /**
     * Every text that can appear on the lock screen, in the notification shade or in Android's
     * notification settings (channel names). Any new notification must be added here (#61).
     */
    private val everyVisibleText: List<String> =
        allTypes.flatMap(CoverNotificationWording::variantsFor) +
            listOf(
                CoverNotificationWording.SOUND_ALERT_COUNTDOWN,
                CoverNotificationWording.SOUND_ALERT_CANCEL,
                CoverNotificationWording.SOUND_LISTENING_TITLE,
                CoverNotificationWording.SOUND_LISTENING_TEXT,
                CoverNotificationWording.LOCATION_SHARING_TITLE,
                CoverNotifier.CHANNEL_NAME,
                SoundAlertNotifier.CHANNEL_NAME,
                SoundListeningNotifier.CHANNEL_NAME,
                LocationSharingNotifier.CHANNEL_NAME,
            )

    @Test
    fun `no notification text or channel name hints at the real app`() {
        // Matched at the start of a word, so "safe" also catches "safety" but "pin" spares "shopping".
        val forbidden = listOf(
            "safe", "sos", "alert", "message", "help", "contact", "trusted", "location", "sound",
            "emergency", "cancel", "police", "danger", "abuse", "violence", "shelter", "hotline",
            "crisis", "911", "pin", "passcode", "unlock", "hidden", "secret", "private", "survivor",
            "support", "partner", "track", "share", "sharing", "chat", "call", "acknowledg", "seen",
            "escape", "exit",
        )
        // "Deal alerts" is a stock grocery-app channel name, so that one phrase is allowed.
        val allowed = Regex("\\bdeal alerts\\b", RegexOption.IGNORE_CASE)
        everyVisibleText.map { it.replace(allowed, "") }.forEach { text ->
            forbidden.forEach { word ->
                val match = Regex("\\b${Regex.escape(word)}", RegexOption.IGNORE_CASE).containsMatchIn(text)
                assertTrue("\"$text\" contains \"$word\"", !match)
            }
        }
    }

    @Test
    fun `no text is a bare summons that could stand for a message`() {
        // "You have 1 new item" reads like a message waiting; cover texts talk about deals instead.
        everyVisibleText.forEach { text ->
            assertTrue("\"$text\" has a count", text.none(Char::isDigit))
            assertTrue("\"$text\" looks like a summons", !Regex("\\byou have\\b", RegexOption.IGNORE_CASE).containsMatchIn(text))
        }
    }
}
