package ca.weeklydeals.app.data.notifications

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import ca.weeklydeals.app.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SoundAlertNotifierTest {

    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private lateinit var notifier: SoundAlertNotifier

    @Before
    fun setUp() {
        shadowOf(manager).setNotificationsEnabled(true)
        notifier = SoundAlertNotifier(context)
    }

    private fun posted(): List<Notification> = shadowOf(manager).allNotifications

    @Test
    fun `the countdown shows only cover text with a timer to the end`() {
        assertTrue(notifier.show(endsAtMillis = 1_700_000_010_000L))

        val notification = posted().single()
        assertEquals("Flash deal ending soon", notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertNull(notification.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertEquals(1_700_000_010_000L, notification.`when`)
        assertTrue(notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(notification.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
    }

    @Test
    fun `the only button is Not interested and it reaches the cancel receiver`() {
        notifier.show(endsAtMillis = 10_000L)

        val action = posted().single().actions.single()
        assertEquals("Not interested", action.title.toString())
        val intent = shadowOf(action.actionIntent).savedIntent
        assertEquals(SoundAlertCancelReceiver::class.java.name, intent.component?.className)
        assertTrue(action.actionIntent.isBroadcast)
    }

    @Test
    fun `tapping the notification opens the cover in a fresh task`() {
        notifier.show(endsAtMillis = 10_000L)

        val intent = shadowOf(posted().single().contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
    }

    @Test
    fun `the channel has a cover name, pops up and makes no sound`() {
        notifier.show(endsAtMillis = 10_000L)

        val channel = manager.getNotificationChannel(SoundAlertNotifier.CHANNEL_ID)
        assertEquals("Flash deals", channel.name)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertNull(channel.sound)
        assertFalse(channel.shouldVibrate())
    }

    @Test
    fun `hide removes it and never touches other deal notifications`() {
        CoverNotifier(context).show(CoverNotificationWording.NEW_MESSAGE)
        notifier.show(endsAtMillis = 10_000L)

        notifier.hide()

        val left = posted().single().extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        assertTrue(left in CoverNotificationWording.variantsFor(CoverNotificationWording.NEW_MESSAGE))
    }

    @Test
    fun `a raised-alert push and the countdown never replace each other`() {
        CoverNotifier(context).show(CoverNotificationWording.ALERT_RAISED)
        notifier.show(endsAtMillis = 10_000L)
        assertEquals(2, posted().size)

        notifier.hide()

        assertEquals("Price drop on your list", posted().single().extras.getCharSequence(Notification.EXTRA_TITLE).toString())
    }

    @Test
    fun `every notification in the app has its own ID`() {
        val coverIds = listOf(
            CoverNotificationWording.NEW_MESSAGE,
            CoverNotificationWording.ALERT_ACKNOWLEDGED,
            CoverNotificationWording.ALERT_RAISED,
        ).map(CoverNotifier::notificationId)
        val ids = coverIds + SoundAlertNotifier.NOTIFICATION_ID + SoundListeningNotifier.NOTIFICATION_ID

        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `nothing is shown when notifications are turned off`() {
        shadowOf(manager).setNotificationsEnabled(false)

        assertFalse(notifier.show(endsAtMillis = 10_000L))
        assertTrue(posted().isEmpty())
    }
}
