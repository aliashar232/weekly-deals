package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.trusted.LastSeenSharingGateway
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

/**
 * The survivor's last-seen sharing toggle (#10, design doc 3.2.5.b). Off by default; while off the
 * server stores no last-seen time and ignores [recordUnlock].
 */
class FirebaseLastSeenSharing(private val functions: FirebaseFunctions) : LastSeenSharingGateway {

    override suspend fun isEnabled(): Boolean = callSharing(emptyMap())

    override suspend fun setEnabled(enabled: Boolean) {
        callSharing(mapOf("enabled" to enabled))
    }

    override suspend fun recordUnlock() {
        functions.getHttpsCallable(RECORD).call(emptyMap<String, Any>()).await()
    }

    private suspend fun callSharing(payload: Map<String, Any>): Boolean {
        val response = functions.getHttpsCallable(SHARING).call(payload).await().data as? Map<*, *>
            ?: error("Unexpected response from the last-seen service.")
        return response["enabled"] as? Boolean ?: error("The last-seen service did not return a setting.")
    }

    private companion object {
        const val SHARING = "lastSeenSharing"
        const val RECORD = "recordLastSeen"
    }
}
