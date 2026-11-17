package ca.weeklydeals.app.data.notifications

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import ca.weeklydeals.app.MainActivity
import ca.weeklydeals.app.R
import kotlin.random.Random

/**
 * Posts the visible notification for a data-only push (#28, design doc 3.3.6.a). The text
 * comes only from [CoverNotificationWording]; nothing from the push except its type is used.
 */
class CoverNotifier(
    private val context: Context,
    private val random: Random = Random.Default,
) {

    private val manager = context.getSystemService(NotificationManager::class.java)

    // Remembers which phrase each notification last showed, so the next one differs (#61).
    // Keyed by notification ID and storing a list position, so the file names no event type.
    private val rotation = context.getSharedPreferences(ROTATION_PREFERENCES, Context.MODE_PRIVATE)

    /** Shows the cover notification for [type]. Returns false when nothing was shown. */
    fun show(type: String?): Boolean {
        val variants = CoverNotificationWording.variantsFor(type)
        if (variants.isEmpty()) return false
        if (manager == null || !manager.areNotificationsEnabled()) return false
        val id = notificationId(type)
        val key = "$LAST_SHOWN$id"
        val previous = variants.getOrNull(rotation.getInt(key, -1))
        val text = CoverNotificationWording.textFor(type, previous, random) ?: return false
        ensureChannel()
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_deals)
            .setContentTitle(text)
            .setContentIntent(openCover())
            .setAutoCancel(true)
            // The wording is already neutral, so the lock screen can show it as is.
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()
        // One ID per type: new messages replace each other, so the count is never shown.
        manager.notify(id, notification)
        remember(key, variants.indexOf(text))
        return true
    }

    // core-ktx's edit {} is only a transitive dependency here, so use the platform API.
    @SuppressLint("UseKtx")
    private fun remember(key: String, index: Int) {
        rotation.edit().putInt(key, index).apply()
    }

    private fun ensureChannel() {
        manager?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    /**
     * Always a fresh task on the cover screen: the gate is never skipped, and whatever was
     * open before is closed (its onStop locks the database).
     */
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
        const val CHANNEL_ID = "deal_alerts"
        const val CHANNEL_NAME = "Deal alerts"
        const val ROTATION_PREFERENCES = "deal_rotation"
        private const val LAST_SHOWN = "last_"

        fun notificationId(type: String?): Int = when (type) {
            CoverNotificationWording.ALERT_ACKNOWLEDGED -> 2
            // Its own ID, so a new message never replaces a raised-alert notification.
            // A cancellation replaces the raised-alert notification it follows.
            CoverNotificationWording.ALERT_RAISED, CoverNotificationWording.ALERT_CANCELLED -> 3
            else -> 1
        }
    }
}
