package ca.weeklydeals.app.data.remote

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class HelpSnapshot(val verified: Boolean, val request: HelpRequest? = null)
data class HelpRequest(val id: String, val text: String, val status: String)

class HelpRequests(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val cipher: ConversationMessageCipher,
    private val pairing: FirebasePairingDataSource,
) {
    private fun slot(pair: String) = db.collection("conversations").document(pair)
        .collection("helpRequests").document("current")

    fun observe(pair: String) = callbackFlow {
        val sub = slot(pair).addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            when {
                error != null -> close(error)
                snapshot == null || snapshot.metadata.isFromCache || snapshot.metadata.hasPendingWrites() -> trySend(null)
                else -> trySend(snapshot)
            }
        }
        awaitClose { sub.remove() }
    }.map { snapshot ->
        if (snapshot == null) return@map HelpSnapshot(false)
        if (!snapshot.exists()) return@map HelpSnapshot(true)
        pairing.prepareEntrySharing(pair)
        HelpSnapshot(true, HelpRequest(checkNotNull(snapshot.getString("id")), cipher.decrypt(pair, checkNotNull(snapshot.getString("body"))),
            checkNotNull(snapshot.getString("status"))))
    }

    suspend fun send(pair: String, text: String) {
        val message = text.trim()
        require(message.length in 1..240)
        val current = pairing.prepareEntrySharing(pair)
        check(pair == "${auth.currentUser?.uid}:${current.partnerUid}")
        val body = cipher.encrypt(pair, message)
        val id = UUID.randomUUID().toString()
        db.runTransaction { tx ->
            val ref = slot(pair)
            check(tx.get(ref).getString("status") != "pending")
            tx.set(ref, mapOf("id" to id, "body" to body, "status" to "pending", "updatedAt" to FieldValue.serverTimestamp()))
        }.await()
    }

    suspend fun respond(pair: String, id: String, status: String) {
        require(status in setOf("accepted", "declined", "cancelled"))
        db.runTransaction { tx ->
            val ref = slot(pair)
            val seen = tx.get(ref)
            check(seen.getString("id") == id && seen.getString("status") == "pending")
            tx.update(ref, mapOf("status" to status, "updatedAt" to FieldValue.serverTimestamp()))
        }.await()
    }
}
