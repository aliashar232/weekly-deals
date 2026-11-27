package ca.weeklydeals.app.data.checkin

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.net.Uri
import androidx.work.*
import ca.weeklydeals.app.MainActivity
import ca.weeklydeals.app.R
import ca.weeklydeals.app.WeeklyDealsApplication
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

class CheckInNotifier(private val context: Context) : CheckInReminder {
    private val manager = context.getSystemService(NotificationManager::class.java)
    override fun show(): Boolean {
        if (manager == null || !manager.areNotificationsEnabled()) return false
        val channel = NotificationChannel(CHANNEL, "Deal reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(null, null); enableVibration(false)
        }
        manager.createNotificationChannel(channel)
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        return try {
            manager.notify(ID, Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_deals)
                .setContentTitle(TITLE).setContentText(BODY)
                .setContentIntent(coverIntent(context)).setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC).build())
            true
        } catch (_: SecurityException) { false }
    }
    override fun hide() { manager?.cancel(ID) }
    companion object {
        const val CHANNEL = "deal_reminders"
        const val ID = 64
        const val TITLE = "Your saved deal is ending soon"
        const val BODY = "Open Weekly Deals to review your saved offers."
    }
}

internal fun coverIntent(context: Context): PendingIntent = PendingIntent.getActivity(context, 64,
    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

/** Exact deadline alarm plus durable WorkManager recovery; neither contains private note/location. */
class AndroidCheckInScheduler(private val context: Context, private val clock: () -> Long = System::currentTimeMillis) : CheckInScheduler {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    override fun canSchedule() = alarms?.canScheduleExactAlarms() == true
    override fun schedule(plan: CheckInPlan) {
        // Persist fallbacks before registering alarms. Revoked exact-alarm access is recoverable,
        // but WorkManager's timing is approximate and is not advertised as an exact replacement.
        CheckInWork.schedule(context, plan, clock())
        runCatching { CheckInWork.watchBattery(context, plan.id) }
        runCatching { LowBatteryWatcher.start(context) }
        val manager = alarms ?: return
        val method = AlarmChoice.pick(canSchedule())
        val deadline = intent(plan.id, false)
        // Plain alarms: setAlarmClock would show an alarm icon and next-alarm text on the lock screen.
        set(manager, method, plan.dueAt, deadline)
        if (!plan.reminded && plan.remindAt > clock()) set(manager, method, plan.remindAt, intent(plan.id, true))
    }
    private fun set(manager: AlarmManager, method: AlarmChoice.Method, at: Long, pending: PendingIntent) {
        when (method) {
            AlarmChoice.Method.EXACT_IDLE -> manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            AlarmChoice.Method.INEXACT_IDLE -> manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }
    override fun cancel(id: String) {
        alarms?.cancel(intent(id, true)); alarms?.cancel(intent(id, false))
        CheckInWork.cancel(context, id)
        runCatching { LowBatteryWatcher.stop(context) }
    }
    private fun intent(id: String, reminder: Boolean): PendingIntent = PendingIntent.getBroadcast(context, 0,
        Intent(context, CheckInAlarmReceiver::class.java)
            .setData(Uri.Builder().scheme("deals-check-in").authority(if (reminder) "remind" else "due").appendPath(id).build())
            .putExtra(CheckInWork.ID, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

object CheckInWork {
    const val ID = "timer_id"
    private const val RECOVER = "recover"
    private fun name(id: String, reminder: Boolean) = "check-in-$id-${if (reminder) "reminder" else "due"}"
    fun schedule(context: Context, plan: CheckInPlan, now: Long) {
        val manager = WorkManager.getInstance(context)
        listOf(false, true).forEach { reminder ->
            if (reminder && (plan.reminded || plan.remindAt <= now)) return@forEach
            val at = if (reminder) plan.remindAt else plan.dueAt
            val request = OneTimeWorkRequestBuilder<CheckInWorker>().setInputData(workDataOf(ID to plan.id))
                .setInitialDelay((at - now).coerceAtLeast(0), TimeUnit.MILLISECONDS).build()
            manager.enqueueUniqueWork(name(plan.id, reminder), ExistingWorkPolicy.REPLACE, request).result.get(5, TimeUnit.SECONDS)
        }
    }
    fun cancel(context: Context, id: String) {
        val manager = WorkManager.getInstance(context)
        manager.cancelUniqueWork(name(id, true)); manager.cancelUniqueWork(name(id, false))
        manager.cancelUniqueWork(batteryName(id))
    }
    private fun batteryName(id: String) = "check-in-$id-battery"
    /** Checks the battery about every 15 minutes while a check-in is active (the system's shortest repeat). */
    fun watchBattery(context: Context, id: String) {
        val request = PeriodicWorkRequestBuilder<CheckInWorker>(15, TimeUnit.MINUTES)
            .setInputData(workDataOf(ID to id, BATTERY to true))
            .setInitialDelay(5, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(batteryName(id), ExistingPeriodicWorkPolicy.REPLACE, request)
    }
    const val BATTERY = "battery"
    fun recover(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("check-in-recovery", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CheckInWorker>().setInputData(workDataOf(RECOVER to true)).build())
    }
}

/** Default reflection constructor works alongside the existing OutboxWorker.Factory. */
class CheckInWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val coordinator = (applicationContext as WeeklyDealsApplication).container.checkIns
        val id = inputData.getString(CheckInWork.ID)
        if (inputData.getBoolean(CheckInWork.BATTERY, false)) {
            val battery = BatteryLevel.read(applicationContext)
            val ok = battery == null || coordinator.onBattery(battery.percent, battery.charging)
            if (ok) Result.success() else Result.retry()
        } else {
            val done = if (id == null) coordinator.recover() else coordinator.tick(id)
            if (done) Result.success() else Result.retry()
        }
    } catch (e: CancellationException) { throw e }
      catch (_: Exception) { Result.retry() }
}

/** Explicit, non-exported alarm endpoint. Local queueing finishes within the broadcast window. */
class CheckInAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(CheckInWork.ID) ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val done = withTimeoutOrNull(8000) { (context.applicationContext as WeeklyDealsApplication).container.checkIns.tick(id) }
                if (done != true) CheckInWork.recover(context)
            } catch (_: Exception) { runCatching { CheckInWork.recover(context) } }
            finally { pending.finish() }
        }
    }
}

/** System-only recovery broadcasts; never opens the private dashboard. */
class CheckInRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in ACTIONS) CheckInWork.recover(context)
    }
    companion object {
        private val ACTIONS = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)
    }
}

data class BatteryReading(val percent: Int, val charging: Boolean)

/** Reads the current battery level from the sticky system broadcast. Nothing is stored. */
object BatteryLevel {
    fun read(context: Context): BatteryReading? {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        return BatteryReading(level * 100 / scale, plugged)
    }
}

/** Which AlarmManager call a check-in uses. Never the alarm-clock API: it is visible on the lock screen. */
object AlarmChoice {
    enum class Method { EXACT_IDLE, INEXACT_IDLE }
    fun pick(exactAllowed: Boolean): Method = if (exactAllowed) Method.EXACT_IDLE else Method.INEXACT_IDLE
}

/**
 * Watches the battery while a check-in is active, by a receiver registered from the app process
 * (no foreground service). It reacts at once when the phone reports a low battery; the periodic
 * WorkManager check stays as the fallback when the process is gone. The coordinator makes sure
 * the low-battery location update goes out at most once per check-in.
 */
object LowBatteryWatcher {
    private var receiver: BroadcastReceiver? = null

    /** Reads the level and charging state from a battery broadcast, or null when it carries no usable level. */
    fun reading(intent: Intent): BatteryReading? {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        return BatteryReading(level * 100 / scale, plugged)
    }

    @Synchronized fun start(context: Context) {
        if (receiver != null) return
        val app = context.applicationContext
        val created = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val reading = if (intent.action == Intent.ACTION_BATTERY_LOW) BatteryLevel.read(context) else reading(intent)
                if (reading == null || !CheckInCoordinator.isLowBattery(reading.percent, reading.charging)) return
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val coordinator = (context.applicationContext as WeeklyDealsApplication).container.checkIns
                        if (!coordinator.onBattery(reading.percent, reading.charging)) CheckInWork.recover(context)
                    } catch (_: Exception) {
                        // The periodic WorkManager check will try again.
                    } finally { pending.finish() }
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_LOW).apply { addAction(Intent.ACTION_BATTERY_CHANGED) }
        androidx.core.content.ContextCompat.registerReceiver(app, created, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        receiver = created
    }

    @Synchronized fun stop(context: Context) {
        val current = receiver ?: return
        receiver = null
        runCatching { context.applicationContext.unregisterReceiver(current) }
    }
}
