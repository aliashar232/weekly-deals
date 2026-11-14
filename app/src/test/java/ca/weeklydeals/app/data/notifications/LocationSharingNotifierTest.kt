package ca.weeklydeals.app.data.notifications

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import ca.weeklydeals.app.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Backlog 57.3: the ongoing notice during live location sharing reads as the deals app.
 * When #61 is merged, add [CoverNotificationWording.LOCATION_SHARING_TITLE] and
 * [LocationSharingNotifier.CHANNEL_NAME] to its shared list in CoverNotificationWordingTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocationSharingNotifierTest {

    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Test
    fun `the notice is the design doc's cover title and nothing else`() {
        val notification = LocationSharingNotifier(context).sharing()

        assertEquals("Checking nearby store prices", notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        listOf(Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_INFO_TEXT)
            .forEach { extra -> assertNull(extra, notification.extras.getCharSequence(extra)) }
        assertNull(notification.tickerText)
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
    }

    @Test
    fun `its channel has a cover name and stays quiet`() {
        LocationSharingNotifier(context).sharing()

        val channel = manager.getNotificationChannel(LocationSharingNotifier.CHANNEL_ID)
        assertEquals("Store prices", channel.name)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
    }

    @Test
    fun `tapping it opens the cover in a fresh task`() {
        val intent = shadowOf(LocationSharingNotifier(context).sharing().contentIntent).savedIntent

        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
    }

    @Test
    fun `it has its own notification ID`() {
        val others = listOf(
            CoverNotifier.notificationId(CoverNotificationWording.NEW_MESSAGE),
            CoverNotifier.notificationId(CoverNotificationWording.ALERT_ACKNOWLEDGED),
            CoverNotifier.notificationId(CoverNotificationWording.ALERT_RAISED),
            SoundAlertNotifier.NOTIFICATION_ID,
            SoundListeningNotifier.NOTIFICATION_ID,
            5, // the sound countdown's ID once #61 is merged
        )
        assertTrue(LocationSharingNotifier.NOTIFICATION_ID !in others)
    }

    @Test
    fun `no word in the title or channel name hints at the real app`() {
        // The same banned words as #61's CoverNotificationWordingTest, matched at the start of a word.
        val forbidden = listOf(
            "safe", "sos", "alert", "message", "help", "contact", "trusted", "location", "sound",
            "emergency", "cancel", "police", "danger", "abuse", "violence", "shelter", "hotline",
            "crisis", "911", "pin", "passcode", "unlock", "hidden", "secret", "private", "survivor",
            "support", "partner", "track", "share", "sharing", "chat", "call", "acknowledg", "seen",
            "escape", "exit", "gps", "where",
        )
        listOf(CoverNotificationWording.LOCATION_SHARING_TITLE, LocationSharingNotifier.CHANNEL_NAME).forEach { text ->
            forbidden.forEach { word ->
                val match = Regex("\\b${Regex.escape(word)}", RegexOption.IGNORE_CASE).containsMatchIn(text)
                assertTrue("\"$text\" contains \"$word\"", !match)
            }
        }
    }
}
