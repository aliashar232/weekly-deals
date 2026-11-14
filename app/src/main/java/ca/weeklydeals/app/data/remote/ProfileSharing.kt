package ca.weeklydeals.app.data.remote

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

data class SharedProfile(val ownerUid: String, val fields: Map<String, String>)

interface ProfileSharing {
    suspend fun publish(fields: Map<String, String>)
    suspend fun loadShared(): List<SharedProfile>
}

/** Only explicitly selected fields cross this boundary; Firestore rules enforce pair access. */
class FirebaseProfileSharing(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : ProfileSharing {
    override suspend fun publish(fields: Map<String, String>) {
        require(fields.keys.all { it in ALLOWED_FIELDS }) { "Only selected profile fields can be shared." }
        require(fields.values.all { it.length <= MAX_FIELD_LENGTH }) { "Shared profile fields are too long." }
        val uid = auth.currentUser?.uid ?: error("Sign in to share profile information.")
        val ref = firestore.collection(SHARED_PROFILES).document(uid)
        if (fields.isEmpty()) {
            if (ref.get().await().exists()) ref.delete().await()
        } else {
            ref.set(mapOf("fields" to fields, "updatedAt" to FieldValue.serverTimestamp())).await()
        }
    }

    override suspend fun loadShared(): List<SharedProfile> {
        val uid = auth.currentUser?.uid ?: error("Sign in to view shared profile information.")
        val pairings = firestore.collection(PAIRINGS).whereEqualTo("trustedUid", uid).whereEqualTo("status", "accepted").get(Source.SERVER).await()
        return pairings.documents.mapNotNull { pairing ->
            val ownerUid = pairing.getString("survivorUid") ?: return@mapNotNull null
            val snapshot = firestore.collection(SHARED_PROFILES).document(ownerUid).get(Source.SERVER).await()
            val rawFields = snapshot.get("fields") as? Map<*, *> ?: return@mapNotNull null
            val fields = rawFields.mapNotNull { (key, value) ->
                if (key is String && key in ALLOWED_FIELDS && value is String) key to value else null
            }.toMap()
            if (fields.isEmpty()) null else SharedProfile(ownerUid, fields)
        }
    }

    private companion object {
        const val SHARED_PROFILES = "sharedProfiles"
        const val PAIRINGS = "pairings"
        const val MAX_FIELD_LENGTH = 4000
        val ALLOWED_FIELDS = setOf("situationSummary", "documentsToGather", "medicalInfo", "emergencyAddress")
    }
}
