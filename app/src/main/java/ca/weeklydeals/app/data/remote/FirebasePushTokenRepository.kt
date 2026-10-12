package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.notifications.PushTokenRepository
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import java.security.MessageDigest
import kotlinx.coroutines.tasks.await

/**
 * Stores the FCM token at `users/{uid}/devices/{hash of token}` (design doc 3.3.3.d), an
 * owner-only path that admins cannot read. Keying by the token's hash means saving the same
 * token twice updates one document, and nothing else needs to be stored on the phone.
 */
class FirebasePushTokenRepository(
    private val firestore: FirebaseFirestore,
    private val messaging: FirebaseMessaging,
) : PushTokenRepository {

    override suspend fun currentToken(): String = messaging.token.await()

    override suspend fun save(uid: String, token: String) {
        require(uid.isNotBlank()) { "No account" }
        require(token.isNotBlank()) { "No token" }
        firestore.collection(FirestorePaths.devices(uid))
            .document(deviceId(token))
            .set(mapOf("token" to token, "updatedAt" to FieldValue.serverTimestamp()))
            .await()
    }

    override suspend fun forget() {
        messaging.deleteToken().await()
    }

    companion object {
        /** A stable document ID for [token] that does not repeat the token itself. */
        fun deviceId(token: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(token.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}
