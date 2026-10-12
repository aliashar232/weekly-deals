package ca.weeklydeals.app.data.remote

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

data class SharedProfile(val ownerUid: String, val fields: Map<String, String>)

interface ProfileSharing {
    suspend fun publish(fields: Map<String, String>)
    suspend fun loadShared(): List<SharedProfile>
}

/** Only explicitly selected fields cross this boundary. Pairing access is checked by the server. */
class FirebaseProfileSharing(private val functions: FirebaseFunctions) : ProfileSharing {
    override suspend fun publish(fields: Map<String, String>) {
        functions.getHttpsCallable("publishSharedProfile").call(mapOf("fields" to fields)).await()
    }

    override suspend fun loadShared(): List<SharedProfile> {
        val response = functions.getHttpsCallable("listSharedProfiles").call().await().data as? Map<*, *>
            ?: error("Invalid profile response")
        return (response["profiles"] as? List<*> ?: error("Invalid profile list")).map { raw ->
            val profile = raw as? Map<*, *> ?: error("Invalid shared profile")
            val fields = profile["fields"] as? Map<*, *> ?: error("Invalid shared fields")
            SharedProfile(profile["ownerUid"] as? String ?: error("Missing profile owner"),
                fields.entries.associate { (key, value) ->
                    (key as? String ?: error("Invalid field")) to (value as? String ?: error("Invalid value"))
                })
        }
    }
}
