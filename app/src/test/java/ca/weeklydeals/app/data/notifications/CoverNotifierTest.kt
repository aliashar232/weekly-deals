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
class CoverNotifierTest {

    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private lateinit var notifier: CoverNotifier

    @Before
    fun setUp() {
        shadowOf(manager).setNotificationsEnabled(true)
        notifier = CoverNotifier(context)
    }

    private fun posted(): List<Notification> = shadowOf(manager).allNotifications

    @Test
    fun `a new message shows only the cover text`() {
        assertTrue(notifier.show(CoverNotificationWording.NEW_MESSAGE))

        val notification = posted().single()
        assertEquals("New deal found!", notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertNull(notification.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertEquals(CoverNotifier.CHANNEL_ID, notification.channelId)
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
    }

    @Test
    fun `the channel has a cover name`() {
        notifier.show(CoverNotificationWording.NEW_MESSAGE)

        assertEquals("Deal alerts", manager.getNotificationChannel(CoverNotifier.CHANNEL_ID).name)
    }

    @Test
    fun `tapping opens the cover in a fresh task`() {
        notifier.show(CoverNotificationWording.NEW_MESSAGE)

        val intent = shadowOf(posted().single().contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
        assertTrue(intent.extras == null || intent.extras!!.isEmpty)
    }

    @Test
    fun `repeated messages replace one notification instead of counting up`() {
        repeat(3) { notifier.show(CoverNotificationWording.NEW_MESSAGE) }

        assertEquals(1, posted().size)
    }

    @Test
    fun `an acknowledged alert shows the list wording`() {
        notifier.show(CoverNotificationWording.ALERT_ACKNOWLEDGED)

        assertEquals(
            "Your list was updated",
            posted().single().extras.getCharSequence(Notification.EXTRA_TITLE).toString(),
        )
    }

    @Test
    fun `an unknown type shows nothing`() {
        assertFalse(notifier.show("something_new"))
        assertFalse(notifier.show(null))

        assertTrue(posted().isEmpty())
    }

    @Test
    fun `nothing is shown when notifications are turned off`() {
        shadowOf(manager).setNotificationsEnabled(false)

        assertFalse(notifier.show(CoverNotificationWording.NEW_MESSAGE))
        assertTrue(posted().isEmpty())
    }
}
