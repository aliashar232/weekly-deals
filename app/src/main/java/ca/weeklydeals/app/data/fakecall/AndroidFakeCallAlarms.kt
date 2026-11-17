package ca.weeklydeals.app.data.fakecall

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** [FakeCallAlarms] on the phone's [AlarmManager]. */
class AndroidFakeCallAlarms(private val context: Context) : FakeCallAlarms {

    private val manager = context.getSystemService(AlarmManager::class.java)

    override fun canScheduleExact(): Boolean = manager.canScheduleExactAlarms()

    override fun schedule(triggerAtMillis: Long, exact: Boolean, callerName: String) {
        val operation = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            ringIntent(callerName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (exact) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
        }
    }

    override fun ringNow(callerName: String) {
        context.sendBroadcast(ringIntent(callerName))
    }

    override fun cancel() {
        // Extras are ignored when PendingIntents are matched, so a bare intent finds the armed one.
        val operation = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, FakeCallReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        ) ?: return
        manager.cancel(operation)
        operation.cancel()
    }

    private fun ringIntent(callerName: String) =
        Intent(context, FakeCallReceiver::class.java).putExtra(FakeCallReceiver.EXTRA_CALLER_NAME, callerName)

    private companion object {
        const val REQUEST_CODE = 6301
    }
}

/** The waiting call's trigger time in plain preferences. Never the caller name. */
class SharedPreferencesFakeCallTimeStore(context: Context) : FakeCallTimeStore {
    private val prefs = context.applicationContext.getSharedPreferences("fake_call_time", Context.MODE_PRIVATE)

    override fun read(): Long? = if (prefs.contains(KEY)) prefs.getLong(KEY, 0L) else null
    override fun write(triggerAtMillis: Long) { prefs.edit().putLong(KEY, triggerAtMillis).apply() }
    override fun clear() { prefs.edit().remove(KEY).apply() }

    private companion object {
        const val KEY = "trigger_at"
    }
}
