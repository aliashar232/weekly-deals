package ca.weeklydeals.app.data.checkin

import ca.weeklydeals.app.data.location.LocationReading
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class CheckInPhase { ACTIVE, CHECKED_IN, CANCELLED, SOS_QUEUED }

data class CheckInPlan(
    val id: String, val owner: String, val startedAt: Long, val dueAt: Long,
    val remindAt: Long, val note: String, val location: LocationReading?,
    val reminded: Boolean = false, val phase: CheckInPhase = CheckInPhase.ACTIVE,
    val destination: String = "", val lowBatteryAlerted: Boolean = false,
) {
    override fun toString() = "CheckInPlan(<private>)"
}

interface CheckInStorage {
    fun read(): CheckInPlan?
    fun write(plan: CheckInPlan?)
}

interface CheckInScheduler {
    fun canSchedule(): Boolean
    fun schedule(plan: CheckInPlan)
    fun cancel(id: String)
}

interface CheckInReminder {
    fun show(): Boolean
    fun hide()
}

/** One durable timer per device/account. All actions and deliveries share the same mutex. */
class CheckInCoordinator(
    private val storage: CheckInStorage,
    private val scheduler: CheckInScheduler,
    private val reminder: CheckInReminder,
    private val owner: () -> String?,
    private val lastLocation: suspend () -> LocationReading?,
    private val queueSos: suspend (id: String, location: LocationReading?, owner: String) -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow<CheckInPlan?>(null)
    val state = mutableState.asStateFlow()

    suspend fun start(minutes: Int, note: String, destination: String = "") = locked {
        require(minutes in 1..1440 && note.length <= MAX_NOTE && destination.length <= MAX_DESTINATION)
        check(scheduler.canSchedule()) { "Alarms and reminders access is needed." }
        val uid = checkNotNull(owner()) { "Sign in first." }
        val old = ownedPlan()
        check(old?.phase != CheckInPhase.ACTIVE) { "A check-in is already active." }
        val location = lastLocation()
        check(owner() == uid) { "The account changed." }
        val now = clock()
        val duration = minutes * 60_000L
        val plan = CheckInPlan(newId(), uid, now, now + duration,
            now + duration - minOf(60_000L, duration / 2), note.trim(), location,
            destination = destination.trim())
        storage.write(plan)
        try { scheduler.schedule(plan) }
        catch (e: Exception) {
            runCatching { scheduler.cancel(plan.id) }
            storage.write(old)
            throw e
        }
        reminder.hide()
        mutableState.value = plan
    }

    /** A check-in exactly at/after the deadline cannot suppress an alert that is already due. */
    suspend fun checkIn(): Boolean = finish(CheckInPhase.CHECKED_IN)
    suspend fun cancel(): Boolean = finish(CheckInPhase.CANCELLED)

    private suspend fun finish(phase: CheckInPhase): Boolean = locked {
        val plan = ownedPlan() ?: return@locked false
        if (plan.phase != CheckInPhase.ACTIVE) return@locked false
        if (clock() >= plan.dueAt) { process(plan); return@locked false }
        save(plan.copy(phase = phase))
        stop(plan.id)
        true
    }

    /** Alarm/worker callbacks carry only the random timer id; stale callbacks do nothing. */
    suspend fun tick(id: String): Boolean = locked {
        val plan = ownedPlan() ?: return@locked true
        if (plan.id != id || plan.phase != CheckInPhase.ACTIVE) return@locked true
        process(plan)
    }

    /** Rebuild alarms after process restart, reboot, app update, or a system clock change. */
    suspend fun recover(): Boolean = locked {
        val plan = ownedPlan() ?: return@locked true
        if (plan.phase != CheckInPhase.ACTIVE) return@locked true
        val result = process(plan)
        val current = mutableState.value
        if (current?.phase == CheckInPhase.ACTIVE && clock() < current.dueAt) scheduler.schedule(current)
        result
    }

    suspend fun accountChanged(uid: String?) = locked {
        val plan = storage.read()
        if (plan != null && plan.owner != uid) { storage.write(null); stop(plan.id); mutableState.value = null }
    }

    /** Cache newer fixes while the private database is open; never requests background location. */
    suspend fun recordLocation(reading: LocationReading, sourceOwner: String? = owner()) = locked {
        val plan = ownedPlan()
        if (plan?.phase == CheckInPhase.ACTIVE && plan.owner == sourceOwner && reading.recordedAt >= (plan.location?.recordedAt ?: Long.MIN_VALUE)) {
            save(plan.copy(location = reading))
        }
    }

    suspend fun clear() = locked {
        storage.read()?.let { stop(it.id) }
        storage.write(null)
        mutableState.value = null
    }

    /**
     * Low-battery alert: while a check-in is active and the phone is not charging, a level at or
     * below [LOW_BATTERY_PERCENT] sends one low-battery location update. Returns false when the alert
     * could not be queued yet, so the caller can try again.
     */
    suspend fun onBattery(percent: Int, charging: Boolean): Boolean = locked {
        val plan = ownedPlan() ?: return@locked true
        if (plan.phase != CheckInPhase.ACTIVE || plan.lowBatteryAlerted || !isLowBattery(percent, charging)) {
            return@locked true
        }
        // A separate id from the missed-check-in alert, so the two never suppress each other.
        if (!queueSos(plan.id + BATTERY_ID_SUFFIX, plan.location, plan.owner)) return@locked false
        save(plan.copy(lowBatteryAlerted = true))
        true
    }

    private suspend fun process(plan: CheckInPlan): Boolean {
        if (clock() >= plan.dueAt) {
            reminder.hide()
            // Same id across crash/retry; the existing backend deduplicates clientAlertId.
            if (!queueSos(plan.id, plan.location, plan.owner)) return false
            save(plan.copy(phase = CheckInPhase.SOS_QUEUED))
            stop(plan.id)
        } else if (clock() >= plan.remindAt && !plan.reminded) {
            if (reminder.show()) save(plan.copy(reminded = true))
        }
        return true
    }

    private fun ownedPlan(): CheckInPlan? {
        val plan = storage.read()
        if (plan != null && plan.owner != owner()) {
            storage.write(null); stop(plan.id); mutableState.value = null
            return null
        }
        mutableState.value = plan
        return plan
    }

    private fun save(plan: CheckInPlan) { storage.write(plan); mutableState.value = plan }
    private fun stop(id: String) { runCatching { scheduler.cancel(id) }; reminder.hide() }
    private suspend fun <T> locked(block: suspend () -> T): T = withContext(Dispatchers.IO) { mutex.withLock { block() } }
    companion object {
        const val MAX_NOTE = 240
        const val MAX_DESTINATION = 60
        /** At or below this level (and not charging) an active check-in sends one low-battery location update. */
        const val LOW_BATTERY_PERCENT = 15
        const val BATTERY_ID_SUFFIX = "-battery"
        fun isLowBattery(percent: Int, charging: Boolean): Boolean = !charging && percent in 0..LOW_BATTERY_PERCENT
        /** True for the client id of a low-battery update, which is not a full crisis SOS. */
        fun isLowBatteryAlertId(clientId: String): Boolean = clientId.endsWith(BATTERY_ID_SUFFIX)
    }
}
