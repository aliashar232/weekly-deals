package ca.weeklydeals.app.data.fakecall

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import ca.weeklydeals.app.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Nothing seen outside the hidden app may use a safety word; a fake call must look like a real one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FakeCallDisguiseTest {

    private val context = RuntimeEnvironment.getApplication()
    private val forbidden = listOf(
        "emergency", "safe", "sos", "alert", "abuse", "help", "violence", "secret", "hidden", "cancel",
        "quick exit", "weekly deals", "deals",
    )

    private fun assertClean(label: String, text: String?) {
        val lower = text.orEmpty().lowercase()
        forbidden.forEach { word -> assertTrue("$label \"$text\" contains \"$word\"", !lower.contains(word)) }
    }

    @Test
    fun `every string seen outside the hidden app is plain phone wording`() {
        listOf(
            R.string.call_channel_name, R.string.call_incoming, R.string.call_answer, R.string.call_decline,
            R.string.call_in_call, R.string.call_end, R.string.call_unknown_caller,
        ).forEach { assertClean("string", context.getString(it)) }
    }

    @Test
    fun `the posted notification and its channel use only that wording`() {
        val manager = context.getSystemService(NotificationManager::class.java)
        shadowOf(manager).setNotificationsEnabled(true)

        FakeCallReceiver().onReceive(context, Intent().putExtra(FakeCallReceiver.EXTRA_CALLER_NAME, "Mom"))

        val notification = shadowOf(manager).allNotifications.single()
        // The caller name is the one thing the survivor chose; everything else must be clean.
        assertClean("title", notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.replace("Mom", ""))
        assertClean("text", notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        notification.actions.forEach { assertClean("action", it.title.toString()) }
        assertClean("channel", manager.getNotificationChannel(IncomingCallNotifier.CHANNEL_ID).name.toString())
        assertClean("channel group", manager.getNotificationChannel(IncomingCallNotifier.CHANNEL_ID).description)
    }
}
