package ca.weeklydeals.app.data.fakecall

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import ca.weeklydeals.app.R

/**
 * The incoming-call notification (63.2). To anyone looking at the phone it is an ordinary call:
 * a neutral "Calls" channel, "Incoming call", the caller's name, and Answer / Decline.
 *
 * The notification itself rings and vibrates (ringtone channel, FLAG_INSISTENT so the sound
 * loops), because with the phone unlocked a full-screen intent shows only as a heads-up. The
 * call screen cancels the notification as it opens and rings itself, so there is never a double
 * ring. Declining or the timeout removes the notification, which stops the sound.
 *
 * With full-screen-intent permission and a locked phone the call screen opens over the lock
 * screen. Otherwise (or if Android 14+ has it turned off) tapping the heads-up opens it.
 */
class IncomingCallNotifier(private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)

    /** Posts the call. Returns false when notifications are turned off for the app. */
    fun show(callerName: String): Boolean {
        if (manager == null || !manager.areNotificationsEnabled()) return false
        ensureChannel()
        val caller = callerName.ifBlank { context.getString(R.string.call_unknown_caller) }
        val person = Person.Builder().setName(caller).setImportant(true).build()
        val open = openCall(REQUEST_OPEN, caller, answer = false)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(caller)
            .setContentText(context.getString(R.string.call_incoming))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(NOTIFICATION_TIMEOUT_MILLIS)
            .setContentIntent(open)
            // Shown over the lock screen when the permission allows it; harmless when it does not.
            .setFullScreenIntent(open, true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    person,
                    declineIntent(),
                    openCall(REQUEST_ANSWER, caller, answer = true),
                ),
            )
            .addPerson(person)
            .build()
        notification.flags = notification.flags or Notification.FLAG_INSISTENT
        manager.notify(NOTIFICATION_ID, notification)
        return true
    }

    fun hide() {
        manager?.cancel(NOTIFICATION_ID)
    }

    private fun ensureChannel() {
        // A channel's sound cannot change once created, so the silent first version is removed.
        manager?.deleteNotificationChannel(OLD_SILENT_CHANNEL_ID)
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.call_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            enableVibration(true)
            vibrationPattern = CallRinger.VIBRATION_PATTERN
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager?.createNotificationChannel(channel)
    }

    private fun openCall(requestCode: Int, caller: String, answer: Boolean): PendingIntent {
        val intent = Intent(context, IncomingCallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(FakeCallReceiver.EXTRA_CALLER_NAME, caller)
            .putExtra(IncomingCallActivity.EXTRA_ANSWER, answer)
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun declineIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_DECLINE,
        Intent(context, FakeCallDeclineReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL_ID = "calls_ring"
        const val OLD_SILENT_CHANNEL_ID = "calls"

        // CoverNotifier uses 1 and 2, the sound countdown 3 and the listening notice 4.
        const val NOTIFICATION_ID = 5

        /** Sent inside the app when Decline is tapped on the notification. */
        const val ACTION_CALL_ENDED = "ca.weeklydeals.app.action.CALL_ENDED"

        /** The call stops ringing after this long, like a missed call. */
        const val NOTIFICATION_TIMEOUT_MILLIS = IncomingCallModel.DEFAULT_RING_TIMEOUT_MILLIS + 5_000L

        private const val REQUEST_OPEN = 1
        private const val REQUEST_ANSWER = 2
        private const val REQUEST_DECLINE = 3
    }
}
