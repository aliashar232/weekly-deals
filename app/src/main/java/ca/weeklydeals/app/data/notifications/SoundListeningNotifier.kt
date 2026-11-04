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
 * The ongoing notification of the sound-detection foreground service (backlog 11.4). Android
 * requires one while the microphone is used in the background; it reads as a deals feature to
 * anyone looking at the phone. The countdown itself stays [SoundAlertNotifier]'s.
 */
class SoundListeningNotifier(private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)

    fun listening(): Notification {
        // Low importance: no sound or pop-up, just the entry Android insists on.
        manager?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW),
        )
        return Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_deals)
            .setContentTitle(CoverNotificationWording.SOUND_LISTENING_TITLE)
            .setContentText(CoverNotificationWording.SOUND_LISTENING_TEXT)
            .setContentIntent(openCover())
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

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
        const val CHANNEL_ID = "deal_finder"
        const val CHANNEL_NAME = "Deal finder"

        // CoverNotifier uses 1 and 2, SoundAlertNotifier 3.
        const val NOTIFICATION_ID = 4
    }
}
