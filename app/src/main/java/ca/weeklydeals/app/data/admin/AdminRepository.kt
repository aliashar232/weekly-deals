package ca.weeklydeals.app.data.admin

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Data behind the admin dashboard (backlog 35.2–35.5). Every read is also enforced by
 * firestore.rules, which allow these collections to admins only; the UI gate is a second line.
 */
interface AdminRepository {
    /** Every survivor account with its status, newest activity first. */
    fun observeUserStatuses(): Flow<List<UserStatusEntry>>

    /** Alerts with status `active`, newest first. */
    fun observeActiveAlerts(): Flow<List<AlertEntry>>

    /** The survivor's last shared position, or null if they are not sharing. */
    fun observeLiveLocation(uid: String): Flow<LiveLocationEntry?>

    /** Staff profiles keyed by uid. */
    fun observeStaff(): Flow<Map<String, StaffProfile>>

    /** Alerts of any status created at or after [sinceMillis], newest first (#62 recent tier). */
    fun observeRecentAlerts(sinceMillis: Long): Flow<List<AlertEntry>>

    /**
     * The medical details attached to active alert [alertId], or null when none are attached or the
     * server has not confirmed them yet. A cached copy is never shown: access ends at resolution.
     */
    fun observeAlertMedical(alertId: String): Flow<AlertMedical?>

    suspend fun resolveAlert(alertId: String): Boolean

    suspend fun assignStaff(survivorUid: String, staffUid: String): Boolean
}

/** Used when Firebase is not configured, and in previews. */
object UnavailableAdminRepository : AdminRepository {
    override fun observeUserStatuses(): Flow<List<UserStatusEntry>> = flowOf(emptyList())

    override fun observeActiveAlerts(): Flow<List<AlertEntry>> = flowOf(emptyList())

    override fun observeLiveLocation(uid: String): Flow<LiveLocationEntry?> = flowOf(null)

    override fun observeStaff(): Flow<Map<String, StaffProfile>> = flowOf(emptyMap())

    override fun observeRecentAlerts(sinceMillis: Long): Flow<List<AlertEntry>> = flowOf(emptyList())

    override fun observeAlertMedical(alertId: String): Flow<AlertMedical?> = flowOf(null)

    override suspend fun resolveAlert(alertId: String): Boolean = false

    override suspend fun assignStaff(survivorUid: String, staffUid: String): Boolean = false
}
