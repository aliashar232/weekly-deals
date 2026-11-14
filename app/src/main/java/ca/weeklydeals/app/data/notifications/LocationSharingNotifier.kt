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
 * The ongoing notification Android requires while live location sharing runs in the background
 * (57.3, design doc 2.7.3 and 3.3.6.a). It stays visible the whole time, so it reads as a deals
 * feature to anyone looking at the phone: a title only, from [CoverNotificationWording].
 */
class LocationSharingNotifier(private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)

    fun sharing(): Notification {
        // Low importance: no sound or pop-up, just the entry Android insists on.
        manager?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW),
        )
        return Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_deals)
            .setContentTitle(CoverNotificationWording.LOCATION_SHARING_TITLE)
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
        const val CHANNEL_ID = "store_prices"
        const val CHANNEL_NAME = "Store prices"

        // CoverNotifier uses 1 to 3, SoundListeningNotifier 4 and the sound countdown 3 (5 after #61).
        const val NOTIFICATION_ID = 6
    }
}
