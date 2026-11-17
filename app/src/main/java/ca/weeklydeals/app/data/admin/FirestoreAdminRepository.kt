package ca.weeklydeals.app.data.admin

import android.util.Log
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.remote.CloudFunctions
import ca.weeklydeals.app.data.remote.FirestorePaths
import ca.weeklydeals.app.data.remote.dto.AlertDto
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.tasks.await
import java.util.Date

/**
 * [AdminRepository] backed by Firestore listeners and the admin callables. Each flow fails with
 * [AdminDataException] when its listener fails (for example, Security Rules deny the read).
 * Logs operation names only, never uids, coordinates or contact details.
 */
class FirestoreAdminRepository(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions,
    private val log: (String) -> Unit = ::debugLog,
) : AdminRepository {

    override fun observeUserStatuses(): Flow<List<UserStatusEntry>> {
        val survivors = firestore.collection(FirestorePaths.USERS)
            .whereEqualTo(ROLE_FIELD, SURVIVOR_ROLE)
            .snapshots("users") { snapshot -> snapshot.documents.map { it.id } }
        val statuses = firestore.collection(FirestorePaths.USER_STATUS)
            .snapshots("userStatus") { snapshot -> snapshot.documents.associate { it.id to it.toUserStatusEntry() } }
        return combine(survivors, statuses) { uids, byUid -> AdminData.joinUserStatuses(uids, byUid) }
    }

    // Sorted in memory so the query needs no composite index.
    override fun observeActiveAlerts(): Flow<List<AlertEntry>> =
        firestore.collection(FirestorePaths.ALERTS)
            .whereEqualTo(STATUS_FIELD, AlertDto.STATUS_ACTIVE)
            .snapshots("alerts") { snapshot -> AdminData.sortAlerts(snapshot.documents.map { it.toAlertEntry() }) }

    override fun observeLiveLocation(uid: String): Flow<LiveLocationEntry?> =
        firestore.document(FirestorePaths.liveLocation(uid)).snapshots("liveLocation") { snapshot ->
            if (!snapshot.exists()) null
            else snapshot.toReading(timeField = "updatedAt")?.let { LiveLocationEntry(uid, it) }
        }

    override fun observeStaff(): Flow<Map<String, StaffProfile>> =
        firestore.collection(FirestorePaths.STAFF_PROFILES).snapshots("staffProfiles") { snapshot ->
            snapshot.documents.associate { doc ->
                doc.id to StaffProfile(
                    uid = doc.id,
                    displayName = doc.getString("displayName").orEmpty(),
                    title = doc.getString("title").orEmpty(),
                    phone = doc.getString("phone").orEmpty(),
                    email = doc.getString("email").orEmpty(),
                )
            }
        }

    // A single-field range query, so it needs no composite index; admins may read every alert.
    override fun observeRecentAlerts(sinceMillis: Long): Flow<List<AlertEntry>> =
        firestore.collection(FirestorePaths.ALERTS)
            .whereGreaterThanOrEqualTo(CREATED_AT_FIELD, Timestamp(Date(sinceMillis)))
            .snapshots("recentAlerts") { snapshot -> AdminData.sortAlerts(snapshot.documents.map { it.toAlertEntry() }) }

    override fun observeAlertMedical(alertId: String): Flow<AlertMedical?> = callbackFlow {
        val registration = firestore.collection(FirestorePaths.ALERTS).document(alertId)
            .collection(MEDICAL_COLLECTION).document(MEDICAL_DOCUMENT)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                when {
                    error != null -> {
                        log("alertMedical listener failed: ${error::class.simpleName}")
                        close(AdminDataException("alertMedical", error))
                    }
                    // Only what the server confirms: a cached copy may outlive the alert.
                    snapshot == null || snapshot.metadata.isFromCache || !snapshot.exists() -> trySend(null)
                    else -> trySend(snapshot.toAlertMedical().takeUnless { it.isEmpty })
                }
            }
        awaitClose { registration.remove() }
    }

    override suspend fun resolveAlert(alertId: String): Boolean =
        call("resolveAlert", CloudFunctions.RESOLVE_ALERT, mapOf("alertId" to alertId))

    override suspend fun assignStaff(survivorUid: String, staffUid: String): Boolean =
        call(
            "assignStaff",
            CloudFunctions.ASSIGN_SUPPORT_STAFF,
            mapOf("survivorUid" to survivorUid, "staffUid" to staffUid),
        )

    private suspend fun call(operation: String, name: String, data: Map<String, Any>): Boolean = try {
        functions.getHttpsCallable(name).call(data).await()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("$operation failed: ${e::class.simpleName}")
        false
    }

    private fun <T> Query.snapshots(operation: String, transform: (QuerySnapshot) -> T): Flow<T> = callbackFlow {
        val registration = addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) {
                log("$operation listener failed: ${error?.let { it::class.simpleName }}")
                close(AdminDataException(operation, error))
            } else {
                trySend(transform(snapshot))
            }
        }
        awaitClose { registration.remove() }
    }

    private fun <T> DocumentReference.snapshots(operation: String, transform: (DocumentSnapshot) -> T): Flow<T> =
        callbackFlow {
            val registration = addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    log("$operation listener failed: ${error?.let { it::class.simpleName }}")
                    close(AdminDataException(operation, error))
                } else {
                    trySend(transform(snapshot))
                }
            }
            awaitClose { registration.remove() }
        }

    private companion object {
        const val ROLE_FIELD = "role"
        const val SURVIVOR_ROLE = "survivor"
        const val STATUS_FIELD = "status"
        const val CREATED_AT_FIELD = "createdAt"
        const val MEDICAL_COLLECTION = "medical"
        const val MEDICAL_DOCUMENT = "info"
        const val TAG = "AdminRepository"

        fun debugLog(message: String) {
            if (BuildConfig.DEBUG) Log.w(TAG, message)
        }
    }
}

internal fun DocumentSnapshot.toUserStatusEntry(): UserStatusEntry = UserStatusEntry(
    uid = id,
    status = UserStatus.fromWire(getString("status")),
    lastSeenAt = getTimestamp("lastSeenAt")?.toDate()?.time,
    activeAlertId = getString("activeAlertId")?.takeIf { it.isNotBlank() },
    assignedStaffUid = getString("assignedStaffUid")?.takeIf { it.isNotBlank() },
)

internal fun DocumentSnapshot.toAlertEntry(): AlertEntry = AlertEntry(
    id = id,
    survivorUid = getString("survivorUid").orEmpty(),
    status = getString("status").orEmpty(),
    // A last shared or last known position keeps the time it was taken, so its age shows.
    location = toReading(timeField = if (getTimestamp("locationRecordedAt") != null) "locationRecordedAt" else "createdAt"),
    createdAt = getTimestamp("createdAt")?.toDate()?.time ?: 0L,
)

internal fun DocumentSnapshot.toAlertMedical(): AlertMedical = AlertMedical(
    allergies = getString("allergies")?.takeIf { it.isNotBlank() },
    conditions = getString("conditions")?.takeIf { it.isNotBlank() },
    medications = getString("medications")?.takeIf { it.isNotBlank() },
    notes = getString("notes")?.takeIf { it.isNotBlank() },
)

/** Null when coordinates are missing or both zero (an alert sent without a fix). */
internal fun DocumentSnapshot.toReading(timeField: String): LocationReading? {
    val latitude = getDouble("latitude") ?: return null
    val longitude = getDouble("longitude") ?: return null
    if (latitude == 0.0 && longitude == 0.0) return null
    return LocationReading(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = getDouble("accuracyMeters") ?: 0.0,
        recordedAt = getTimestamp(timeField)?.toDate()?.time ?: 0L,
    )
}
