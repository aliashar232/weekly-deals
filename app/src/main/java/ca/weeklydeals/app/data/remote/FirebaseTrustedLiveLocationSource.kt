package ca.weeklydeals.app.data.remote

import android.util.Log
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.data.trusted.TrustedLiveLocation
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/**
 * The trusted person's view of `liveLocations/{survivorUid}` (#57, design doc 3.2.5.b, 3.3.3.d).
 *
 * Security Rules let this account read the document only while its uid is in `viewers`. A missing
 * document (sharing never started or stopped, 3.3.3.e) and a removed viewer are both refused with
 * PERMISSION_DENIED, so every failure reads as "not shared": the position is dropped at once and
 * the listener is tried again every [retryMillis], the survivor's own upload interval.
 * Logs operation names only, never uids or coordinates.
 */
class FirebaseTrustedLiveLocationSource(
    private val firestore: FirebaseFirestore,
    private val retryMillis: Long = RETRY_MS,
    private val log: (String) -> Unit = ::debugLog,
) {
    fun observe(survivorUid: String): Flow<TrustedLiveLocation?> {
        if (survivorUid.isBlank() || '/' in survivorUid) return flowOf(null)
        return retryingLiveLocation(retryMillis, log) { listen(survivorUid) }
    }

    private fun listen(survivorUid: String): Flow<TrustedLiveLocation?> = callbackFlow {
        val registration = firestore.document(FirestorePaths.liveLocation(survivorUid))
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                when {
                    error != null -> close(error)
                    // Only what the server confirms: a cached copy may outlive a revoked share.
                    snapshot == null || snapshot.metadata.isFromCache -> Unit
                    else -> trySend(snapshot.toTrustedLiveLocation())
                }
            }
        awaitClose { registration.remove() }
    }

    companion object {
        const val RETRY_MS = 60_000L
        private const val TAG = "TrustedLiveLocation"

        private fun debugLog(message: String) {
            if (BuildConfig.DEBUG) Log.w(TAG, message)
        }
    }
}

/**
 * Follows [listen] and, whenever it fails or ends, emits null (not shared) and listens again
 * after [retryMillis]. Repeated values are dropped. Only upstream errors are caught, so a
 * collector's own failure still reaches it.
 */
internal fun retryingLiveLocation(
    retryMillis: Long,
    log: (String) -> Unit,
    listen: () -> Flow<TrustedLiveLocation?>,
): Flow<TrustedLiveLocation?> = flow {
    while (true) {
        emitAll(listen().catch { log("liveLocation listener stopped: ${it::class.simpleName}") })
        emit(null)
        delay(retryMillis)
    }
}.distinctUntilChanged()

/** Null when the document is gone or has no position. */
internal fun DocumentSnapshot.toTrustedLiveLocation(): TrustedLiveLocation? {
    if (!exists()) return null
    val latitude = getDouble("latitude") ?: return null
    val longitude = getDouble("longitude") ?: return null
    return TrustedLiveLocation(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = getDouble("accuracyMeters") ?: 0.0,
        updatedAt = getTimestamp("updatedAt")?.toDate()?.time ?: 0L,
    )
}
