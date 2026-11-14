package ca.weeklydeals.app.data.fakecall

/** When the fake call should ring, counted from the moment the survivor taps Schedule. */
enum class FakeCallDelay(val delayMillis: Long) {
    NOW(0L),
    IN_ONE_MINUTE(60_000L),
    IN_FIVE_MINUTES(5 * 60_000L),
}

/**
 * The part of the phone's alarm system the scheduler needs, so the timing rules can be tested on
 * the JVM. The caller name travels inside the alarm's PendingIntent and nowhere else.
 */
interface FakeCallAlarms {
    /** True when the user allowed exact alarms (Alarms & reminders) for this app. */
    fun canScheduleExact(): Boolean

    /** Arms one alarm at [triggerAtMillis]; arming again replaces the earlier alarm. */
    fun schedule(triggerAtMillis: Long, exact: Boolean, callerName: String)

    /** Rings straight away, without going through the alarm clock. */
    fun ringNow(callerName: String)

    /** Removes the armed alarm, if there is one. */
    fun cancel()
}

/** What [FakeCallScheduler.schedule] decided. */
data class FakeCallSchedule(val triggerAtMillis: Long, val exact: Boolean)

/**
 * Schedules the fake incoming call (story 63.1). Only the time is remembered, in memory: the
 * caller name is never stored anywhere but the alarm's PendingIntent, and nothing here touches
 * the encrypted database, so the call still rings after Quick Exit locks the hidden app (63.3).
 */
class FakeCallScheduler(
    private val alarms: FakeCallAlarms,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var scheduledAt: Long? = null

    fun canScheduleExact(): Boolean = alarms.canScheduleExact()

    fun schedule(callerName: String, delay: FakeCallDelay): FakeCallSchedule {
        val triggerAt = clock() + delay.delayMillis
        val exact = alarms.canScheduleExact()
        if (delay == FakeCallDelay.NOW) {
            // A call that is wanted now must not wait for an inexact alarm window.
            alarms.cancel()
            alarms.ringNow(callerName)
            scheduledAt = null
        } else {
            alarms.schedule(triggerAt, exact, callerName)
            scheduledAt = triggerAt
        }
        return FakeCallSchedule(triggerAt, exact)
    }

    /** The time of the call still waiting to ring, or null when none is (or the app restarted). */
    fun scheduledAtMillis(): Long? = scheduledAt?.takeIf { it > clock() }

    fun cancel() {
        alarms.cancel()
        scheduledAt = null
    }
}
