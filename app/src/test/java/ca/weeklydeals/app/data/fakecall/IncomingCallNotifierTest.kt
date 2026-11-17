package ca.weeklydeals.app.data.fakecall

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.content.Intent
import androidx.core.app.NotificationCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IncomingCallNotifierTest {

    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Before
    fun setUp() {
        shadowOf(manager).setNotificationsEnabled(true)
    }

    private fun posted(): List<Notification> = shadowOf(manager).allNotifications

    private fun ring(caller: String) {
        FakeCallReceiver().onReceive(context, Intent().putExtra(FakeCallReceiver.EXTRA_CALLER_NAME, caller))
    }

    @Test
    fun `the alarm broadcast posts a call notification with the caller name`() {
        ring("Mom")

        val notification = posted().single()
        assertEquals("Mom", notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("Incoming call", notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(Notification.CATEGORY_CALL, notification.category)
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
    }

    @Test
    fun `it carries a full-screen intent to the call screen with the caller name`() {
        ring("Work")

        val notification = posted().single()
        val fullScreen = notification.fullScreenIntent
        assertNotNull(fullScreen)
        val intent = shadowOf(fullScreen).savedIntent
        assertEquals(IncomingCallActivity::class.java.name, intent.component?.className)
        assertEquals("Work", intent.getStringExtra(FakeCallReceiver.EXTRA_CALLER_NAME))
        assertFalse(intent.getBooleanExtra(IncomingCallActivity.EXTRA_ANSWER, true))
        // Tapping the notification (the path without full-screen permission) opens the same screen.
        val tap = shadowOf(notification.contentIntent).savedIntent
        assertEquals(IncomingCallActivity::class.java.name, tap.component?.className)
    }

    @Test
    fun `answer opens the call in progress and decline is a broadcast`() {
        ring("Sam")

        val actions = posted().single().actions
        assertEquals(listOf("Decline", "Answer"), actions.map { it.title.toString() })
        val decline = actions.first { it.title.toString() == "Decline" }
        assertTrue(decline.actionIntent.isBroadcast)
        assertEquals(FakeCallDeclineReceiver::class.java.name, shadowOf(decline.actionIntent).savedIntent.component?.className)
        val answer = actions.first { it.title.toString() == "Answer" }
        assertTrue(answer.actionIntent.isActivity)
        val answerIntent = shadowOf(answer.actionIntent).savedIntent
        assertTrue(answerIntent.getBooleanExtra(IncomingCallActivity.EXTRA_ANSWER, false))
        assertEquals("Sam", answerIntent.getStringExtra(FakeCallReceiver.EXTRA_CALLER_NAME))
    }

    @Test
    fun `it uses the call style for an incoming call`() {
        ring("Mom")

        val type = posted().single().extras.getInt(NotificationCompat.EXTRA_CALL_TYPE)
        assertEquals(1, type) // CallStyle.CALL_TYPE_INCOMING
    }

    @Test
    fun `the channel is called Calls, pops up, rings and vibrates`() {
        ring("Mom")

        val channel = manager.getNotificationChannel(IncomingCallNotifier.CHANNEL_ID)
        assertEquals("Calls", channel.name)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertEquals(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), channel.sound)
        assertEquals(AudioAttributes.USAGE_NOTIFICATION_RINGTONE, channel.audioAttributes.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_SONIFICATION, channel.audioAttributes.contentType)
        assertTrue(channel.shouldVibrate())
        assertTrue(CallRinger.VIBRATION_PATTERN.contentEquals(channel.vibrationPattern))
    }

    @Test
    fun `the notification loops its sound until it is handled`() {
        ring("Mom")

        assertTrue(posted().single().flags and Notification.FLAG_INSISTENT != 0)
    }

    @Test
    fun `the old silent channel is deleted`() {
        manager.createNotificationChannel(
            NotificationChannel(IncomingCallNotifier.OLD_SILENT_CHANNEL_ID, "Calls", NotificationManager.IMPORTANCE_HIGH),
        )

        ring("Mom")

        assertNull(manager.getNotificationChannel(IncomingCallNotifier.OLD_SILENT_CHANNEL_ID))
        assertNotNull(manager.getNotificationChannel(IncomingCallNotifier.CHANNEL_ID))
    }

    @Test
    fun `the call screen cancels the notification as it starts`() {
        ring("Mom")
        val intent = Intent(context, IncomingCallActivity::class.java)
            .putExtra(FakeCallReceiver.EXTRA_CALLER_NAME, "Mom")

        Robolectric.buildActivity(IncomingCallActivity::class.java, intent).create().start().resume()

        assertTrue(posted().isEmpty())
    }

    @Test
    fun `the alarm clears the remembered time`() {
        val store = SharedPreferencesFakeCallTimeStore(context)
        store.write(123L)

        ring("Mom")

        assertNull(store.read())
    }

    @Test
    fun `a blank caller shows a plain placeholder`() {
        ring("")

        assertEquals("Unknown", posted().single().extras.getCharSequence(Notification.EXTRA_TITLE).toString())
    }

    @Test
    fun `nothing is posted when notifications are off`() {
        shadowOf(manager).setNotificationsEnabled(false)

        ring("Mom")

        assertTrue(posted().isEmpty())
    }

    @Test
    fun `declining removes the notification and tells the call screen`() {
        ring("Mom")

        FakeCallDeclineReceiver().onReceive(context, Intent())

        assertTrue(posted().isEmpty())
        val sent = shadowOf(context).broadcastIntents.map { it.action }
        assertTrue(IncomingCallNotifier.ACTION_CALL_ENDED in sent)
    }

    @Test
    fun `the ring does not need the encrypted database or the app container`() {
        // The receiver only builds a notifier from the context; ringing works with a bare application.
        ring("Mom")
        assertEquals(1, posted().size)
    }
}
