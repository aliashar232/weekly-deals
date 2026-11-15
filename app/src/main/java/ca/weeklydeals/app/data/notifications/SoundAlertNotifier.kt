package ca.weeklydeals.app.data.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import ca.weeklydeals.app.MainActivity
import ca.weeklydeals.app.R

/**
 * The only visible part of a sound-triggered SOS countdown (backlog 11.3): a cover-worded
 * notification with a running timer and a button that cancels. It is a flash deal to anyone else
 * looking at the phone, and cancelling only stops an alert, so nothing reveals the real app.
 *
 * The channel is silent: a sound would draw the attention of whoever is in the room.
 */
class SoundAlertNotifier(private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)

    /** Shows the countdown ending at [endsAtMillis]. Returns false when nothing was shown. */
    fun show(endsAtMillis: Long): Boolean {
        if (manager == null || !manager.areNotificationsEnabled()) return false
        ensureChannel()
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_deals)
            .setContentTitle(CoverNotificationWording.SOUND_ALERT_COUNTDOWN)
            .setWhen(endsAtMillis)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(openCover())
            .addAction(
                Notification.Action.Builder(null, CoverNotificationWording.SOUND_ALERT_CANCEL, cancelIntent()).build(),
            )
            // The wording is already neutral, so the lock screen can show it as is.
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
        return true
    }

    fun hide() {
        manager?.cancel(NOTIFICATION_ID)
    }

    private fun ensureChannel() {
        // High importance so it pops up over whatever is open; no sound or vibration.
        val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)
            enableVibration(false)
        }
        manager?.createNotificationChannel(channel)
    }

    private fun cancelIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, SoundAlertCancelReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Same as [CoverNotifier]: a fresh task on the cover, so the gate is never skipped. */
    private fun openCover(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        const val CHANNEL_ID = "flash_deals"
        const val CHANNEL_NAME = "Flash deals"

        // CoverNotifier uses 1 to 3 and SoundListeningNotifier 4. Sharing an ID would let a push
        // replace the countdown (losing its cancel button) and let hide() clear that push.
        const val NOTIFICATION_ID = 5
    }
}
