package ca.weeklydeals.app.data.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ca.weeklydeals.app.MainActivity
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.weather.CoverVariant
import ca.weeklydeals.app.data.weather.CoverVariantStore

/**
 * Private reminders (story #102): court dates, benefit deadlines and other after-leaving dates.
 *
 * The encrypted database is closed while the app is locked, so the alarm cannot read the real
 * label when it fires, and the label is never put in the PendingIntent either (an alarm entry can
 * be read by other tools on the phone). The notification shows a grocery-style line from
 * [ReminderWording], or, when companion mode is on at fire time, one neutral line that says
 * something is scheduled without saying what.
 */
object ReminderWording {
    val disguised = listOf(
        "Your pickup order is ready",
        "Reminder: your saved deals end soon",
        "Your weekly basket is waiting",
    )

    /** What the notification says. [companion] is the cover at fire time; [companionText] is the neutral localized line. */
    fun text(id: Long, companion: Boolean, companionText: String): String =
        if (companion) companionText
        else disguised[Math.floorMod(id, disguised.size.toLong()).toInt()]

    /** The default time to remind: 9:00 the day before [eventMillis] (local), never in the past. */
    fun dayBeforeAtNine(eventMillis: Long, nowMillis: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Long? {
        val event = java.time.Instant.ofEpochMilli(eventMillis).atZone(zone)
        val at = event.toLocalDate().minusDays(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        return when {
            at > nowMillis -> at
            eventMillis > nowMillis -> nowMillis + 60_000L
            else -> null
        }
    }

    const val MAX_LABEL = 80
}

class PrivateReminderScheduler(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    /** Schedules (or replaces) reminder [id]. Inexact on purpose: no exact-alarm permission needed. */
    fun schedule(id: Long, atMillis: Long) {
        alarms?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending(id))
    }

    fun cancel(id: Long) {
        alarms?.cancel(pending(id))
    }

    private fun pending(id: Long): PendingIntent {
        val intent = Intent(context, PrivateReminderReceiver::class.java)
            .setAction(ACTION)
            .setData(android.net.Uri.parse("reminder://$id"))
            .putExtra(EXTRA_ID, id)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        const val ACTION = "ca.weeklydeals.app.REMINDER"
        const val EXTRA_ID = "id"
        fun coverStore(context: Context) =
            CoverVariantStore(context.getSharedPreferences(CoverVariantStore.PREFS_NAME, Context.MODE_PRIVATE))
    }
}

class PrivateReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PrivateReminderScheduler.ACTION) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        val id = intent.getLongExtra(PrivateReminderScheduler.EXTRA_ID, 0L)
        val companion = PrivateReminderScheduler.coverStore(context).get() == CoverVariant.COMPANION
        // After a data erase there is no PIN file: stay silent if an old alarm still fires.
        if (!java.io.File(context.noBackupFilesDir, ca.weeklydeals.app.data.crypto.KeyManager.GATE_FILE_NAME).exists()) return
        val text = ReminderWording.text(id, companion, context.getString(R.string.hardening_reminder_companion))
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_deals)
            .setContentTitle(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(if (companion) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PUBLIC)
            .build()
        manager.notify(NOTIFICATION_BASE + Math.floorMod(id, 1000L).toInt(), notification)
    }

    companion object {
        // Same neutral channel name family as the other cover notifications.
        const val CHANNEL_ID = "deal_reminders"
        const val CHANNEL_NAME = "Order reminders"
        const val NOTIFICATION_BASE = 4000
    }
}
