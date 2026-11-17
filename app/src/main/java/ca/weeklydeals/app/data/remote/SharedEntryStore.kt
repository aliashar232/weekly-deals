package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.ContactRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

data class SharedEntry(val id: String, val type: NoteType, val title: String, val body: String)
data class EntryRecipient(val conversationId: String, val name: String, val shared: Boolean, val paired: Boolean)

class SharedEntryStore(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val cipher: ConversationMessageCipher,
    private val pairing: FirebasePairingDataSource,
    private val callable: CallableInvoker? = null,
    private val contacts: () -> ContactRepository?,
) {
    private fun uid() = checkNotNull(auth.currentUser?.uid) { "Sign in first." }
    private fun entries(conversationId: String, ownerUid: String) = firestore
        .collection("conversations").document(conversationId)
        .collection("sharedEntries").document(ownerUid).collection("entries")

    suspend fun recipients(entryId: String): List<EntryRecipient> {
        val owner = uid()
        val pairs = pairing.sharingPairings().associateBy { it.conversationId }
        val conversations = firestore.collection("conversations")
            .whereArrayContains("members", owner).get(Source.SERVER).await()
        return conversations.documents.mapNotNull { doc ->
            if (!doc.id.startsWith("$owner:")) return@mapNotNull null
            val pair = pairs[doc.id]
            val shared = entries(doc.id, owner).document(entryId).get(Source.SERVER).await().exists()
            if (pair == null && !shared) return@mapNotNull null
            val name = pair?.let { contacts()?.get(it.contactId)?.name }
                ?: "Trusted contact • ${doc.id.substringAfter(':').takeLast(6)}"
            EntryRecipient(doc.id, name, shared, pair != null)
        }
    }

    suspend fun share(conversationId: String, entry: SharedEntry) {
        val owner = uid()
        val current = pairing.prepareEntrySharing(conversationId)
        check(current.conversationId == conversationId && conversationId == "$owner:${current.partnerUid}")
        val plain = JSONObject().put("id", entry.id).put("type", entry.type.name)
            .put("title", entry.title).put("body", entry.body).toString()
        val encrypted = cipher.encrypt(conversationId, plain)
        require(encrypted.length <= 65536) { "This entry is too long to share." }
        val reference = entries(conversationId, owner).document(entry.id)
        // Transactions require a server commit and cannot leave an offline write queued.
        firestore.runTransaction { transaction ->
            val marker = firestore.collection("users").document(owner)
                .collection("journalEntryDeletions").document(entry.id)
            check(!transaction.get(marker).exists()) { "This entry is being deleted." }
            transaction.set(reference, mapOf(
                "ownerUid" to owner, "entryId" to entry.id,
                "recipientUid" to current.partnerUid, "body" to encrypted, "sharedAt" to FieldValue.serverTimestamp(),
            ))
        }.await()
    }

    suspend fun unshare(conversationId: String, entryId: String) {
        val reference = entries(conversationId, uid()).document(entryId)
        firestore.runTransaction { transaction -> transaction.delete(reference) }.await()
    }

    suspend fun confirmDeletion(entryId: String) {
        val result = checkNotNull(callable).call(CloudFunctions.DELETE_SHARED_JOURNAL_ENTRY,
            mapOf("entryId" to entryId)) as? Map<*, *>
        check(result?.get("cleaned") == true) { "Deletion cleanup was not confirmed." }
    }

    /** A null snapshot clears the private view on disconnect, cache replay, or lost authorization. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(conversationId: String, ownerUid: String): Flow<List<SharedEntry>?> =
        snapshots(conversationId, ownerUid)
        .combine(pairingStatus(conversationId, ownerUid)) { snapshot, accepted -> snapshot.takeIf { accepted } }
        .transformLatest { snapshot ->
            emit(null)
            if (snapshot == null) return@transformLatest
            val current = pairing.prepareEntrySharing(conversationId)
            check(current.partnerUid == ownerUid && current.conversationId == conversationId)
            val decodedEntries = snapshot.documents.sortedByDescending { it.getTimestamp("sharedAt") }.map { doc ->
                val decoded = JSONObject(cipher.decrypt(conversationId, checkNotNull(doc.getString("body"))))
                check(decoded.getString("id") == doc.id)
                SharedEntry(doc.id, NoteType.valueOf(decoded.getString("type")),
                    decoded.getString("title"), decoded.getString("body"))
            }
            emit(decodedEntries)
        }

    private fun snapshots(conversationId: String, ownerUid: String) = callbackFlow<QuerySnapshot?> {
        val registration = entries(conversationId, ownerUid).addSnapshotListener(MetadataChanges.INCLUDE) { data, error ->
            if (error != null || data == null || data.metadata.isFromCache || data.metadata.hasPendingWrites()) trySend(null)
            else trySend(data)
        }
        awaitClose { registration.remove() }
    }

    private fun pairingStatus(conversationId: String, ownerUid: String) = callbackFlow {
        val recipient = uid()
        val registration = firestore.collection("pairings").document(conversationId)
            .addSnapshotListener(MetadataChanges.INCLUDE) { data, error ->
                trySend(error == null && data != null && !data.metadata.isFromCache &&
                    data.getString("status") == "accepted" && data.getString("survivorUid") == ownerUid &&
                    data.getString("trustedUid") == recipient)
            }
        awaitClose { registration.remove() }
    }
}
