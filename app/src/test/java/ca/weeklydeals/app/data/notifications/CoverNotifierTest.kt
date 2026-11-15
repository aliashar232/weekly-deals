package ca.weeklydeals.app.data.notifications

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import ca.weeklydeals.app.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.random.Random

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

    private fun Notification.title(): String = extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    /** Always takes the first remaining choice, so the rotation can be followed step by step. */
    private val firstChoice = object : Random() {
        override fun nextBits(bitCount: Int): Int = 0
    }

    @Test
    fun `a new message shows only the cover text`() {
        assertTrue(notifier.show(CoverNotificationWording.NEW_MESSAGE))

        val notification = posted().single()
        assertTrue(notification.title() in CoverNotificationWording.variantsFor(CoverNotificationWording.NEW_MESSAGE))
        assertNull(notification.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertEquals(CoverNotifier.CHANNEL_ID, notification.channelId)
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
    }

    @Test
    fun `every push type shows a cover title and nothing else`() {
        listOf(
            CoverNotificationWording.NEW_MESSAGE,
            CoverNotificationWording.ALERT_ACKNOWLEDGED,
            CoverNotificationWording.ALERT_RAISED,
            CoverNotificationWording.ALERT_CANCELLED,
        ).forEach { type ->
            manager.cancelAll()
            assertTrue(notifier.show(type))

            val notification = posted().single()
            assertTrue(notification.title() in CoverNotificationWording.variantsFor(type))
            listOf(
                Notification.EXTRA_TEXT,
                Notification.EXTRA_SUB_TEXT,
                Notification.EXTRA_BIG_TEXT,
                Notification.EXTRA_INFO_TEXT,
                Notification.EXTRA_SUMMARY_TEXT,
            ).forEach { extra -> assertNull("$type sets $extra", notification.extras.getCharSequence(extra)) }
            assertNull(notification.tickerText)
            assertNull(notification.publicVersion)
            assertEquals(0, notification.number)
        }
    }

    @Test
    fun `the same phrase never shows twice in a row`() {
        val titles = (1..30).map {
            notifier.show(CoverNotificationWording.NEW_MESSAGE)
            posted().single().title()
        }

        titles.zipWithNext().forEach { (before, after) -> assertNotEquals(before, after) }
        assertTrue(titles.toSet().size > 1)
    }

    @Test
    fun `the rotation continues after the app restarts`() {
        val variants = CoverNotificationWording.variantsFor(CoverNotificationWording.NEW_MESSAGE)
        CoverNotifier(context, firstChoice).show(CoverNotificationWording.NEW_MESSAGE)
        assertEquals(variants[0], posted().single().title())

        // A push after the process was killed builds a fresh notifier.
        CoverNotifier(context, firstChoice).show(CoverNotificationWording.NEW_MESSAGE)

        assertEquals(variants[1], posted().single().title())
    }

    @Test
    fun `messages and acknowledgements rotate separately`() {
        val acknowledgements = CoverNotificationWording.variantsFor(CoverNotificationWording.ALERT_ACKNOWLEDGED)
        val rotating = CoverNotifier(context, firstChoice)
        rotating.show(CoverNotificationWording.NEW_MESSAGE)
        rotating.show(CoverNotificationWording.NEW_MESSAGE)

        rotating.show(CoverNotificationWording.ALERT_ACKNOWLEDGED)

        assertEquals(
            acknowledgements[0],
            shadowOf(manager).getNotification(CoverNotifier.notificationId(CoverNotificationWording.ALERT_ACKNOWLEDGED)).title(),
        )
    }

    @Test
    fun `the rotation file names no event and holds no text`() {
        notifier.show(CoverNotificationWording.NEW_MESSAGE)
        notifier.show(CoverNotificationWording.ALERT_ACKNOWLEDGED)

        val stored = context.getSharedPreferences(CoverNotifier.ROTATION_PREFERENCES, 0).all
        assertTrue(stored.isNotEmpty())
        stored.forEach { (key, value) ->
            assertTrue(key, Regex("last_[0-9]+").matches(key))
            assertTrue("$value", value is Int)
        }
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

        assertTrue(posted().single().title() in CoverNotificationWording.variantsFor(CoverNotificationWording.ALERT_ACKNOWLEDGED))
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
