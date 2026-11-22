package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.ContactRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class EntryRecipient(val conversationId: String, val name: String, val shared: Boolean, val paired: Boolean)
data class AccessContact(val conversationId: String, val name: String, val paired: Boolean)
data class AccessEntry(
    val conversationId: String,
    val id: String,
    val entry: SharedEntry?,
    val sharedAt: Timestamp,
)

class SharedEntryStore(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val cipher: ConversationMessageCipher,
    private val pairing: FirebasePairingDataSource,
    private val callable: CallableInvoker? = null,
    private val contacts: () -> ContactRepository?,
) {
    val plans = PairedPlans(firestore, cipher, pairing)
    val helpRequests = HelpRequests(firestore, auth, cipher, pairing)

    private fun uid() = checkNotNull(auth.currentUser?.uid) { "Sign in first." }
    private fun entries(conversationId: String, ownerUid: String) = firestore
        .collection("conversations").document(conversationId)
        .collection("sharedEntries").document(ownerUid).collection("entries")

    private suspend fun ownerContacts(owner: String): List<AccessContact> {
        val pairs = pairing.sharingPairings().associateBy { it.conversationId }
        val conversations = firestore.collection("conversations")
            .whereArrayContains("members", owner).get(Source.SERVER).await()
        return conversations.documents.mapNotNull { doc ->
            if (!doc.id.startsWith("$owner:")) return@mapNotNull null
            val pair = pairs[doc.id]
            val name = pair?.let { contacts()?.get(it.contactId)?.name }
                ?: "Trusted contact • ${doc.id.substringAfter(':').takeLast(6)}"
            AccessContact(doc.id, name, pair != null)
        }.sortedWith(compareBy<AccessContact> { it.name.lowercase() }.thenBy { it.conversationId })
    }

    data class Visibility(val label: String, val reason: String)
    suspend fun visibility(contact: AccessContact): List<Visibility> {
        val owner = uid()
        checkOwnerConversation(owner, contact.conversationId)
        val recipient = contact.conversationId.removePrefix("$owner:")
        val result = accessEntries(contact.conversationId).map { row ->
            val entry = row.entry
            val label = entry?.title?.takeIf { it.isNotBlank() } ?: entry?.body?.take(65) ?: "Record " + row.id.takeLast(6)
            Visibility(label, if (entry?.isExcerpt == true) "Selected sentences · until removed" else "Shared record · until removed")
        }.toMutableList()
        val docs = firestore.collection("sharedDocs").whereEqualTo("ownerUid", owner).get(Source.SERVER).await()
        for (doc in docs.documents) {
            if ((doc.get("trustedKeys") as? Map<*, *>)?.containsKey(recipient) == true &&
                (doc.get("allowedUids") as? List<*>)?.contains(recipient) == true) {
                result += Visibility(doc.getString("fileName") ?: "Document", "Document shared with this contact · until revoked")
            }
        }
        val plan = firestore.collection("conversations").document(contact.conversationId).collection("sharedPlan")
            .document("current").get(Source.SERVER).await()
        if (plan.exists()) result += Visibility("Our shared plan", "Shared through this pairing · while paired")
        check(uid() == owner)
        return result
    }

    suspend fun recipients(entryId: String): List<EntryRecipient> {
        val owner = uid()
        return ownerContacts(owner).mapNotNull { contact ->
            val shared = entries(contact.conversationId, owner).document(entryId).get(Source.SERVER).await().exists()
            if (!contact.paired && !shared) return@mapNotNull null
            EntryRecipient(contact.conversationId, contact.name, shared, contact.paired)
        }.also { check(uid() == owner) }
    }

    /** Include former pairings with remaining cloud copies so the owner can still remove them. */
    suspend fun accessContacts(): List<AccessContact> {
        val owner = uid()
        return ownerContacts(owner).filter { contact ->
            contact.paired || !entries(contact.conversationId, owner).limit(1).get(Source.SERVER).await().isEmpty
        }.also { check(uid() == owner) }
    }

    suspend fun accessEntries(conversationId: String): List<AccessEntry> {
        val owner = uid()
        checkOwnerConversation(owner, conversationId)
        val snapshot = entries(conversationId, owner).get(Source.SERVER).await()
        check(!snapshot.metadata.isFromCache && !snapshot.metadata.hasPendingWrites())
        if (snapshot.isEmpty) return emptyList()

        // A former pairing or a replacement device may no longer have its keys. The owner
        // can still identify and revoke the cloud copy without recovering the original text.
        val keysReady = try {
            val current = pairing.prepareEntrySharing(conversationId)
            current.conversationId == conversationId && conversationId == "$owner:${current.partnerUid}"
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        return snapshot.documents.map { document ->
            val entry = if (keysReady) try {
                decode(conversationId, document)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } else null
            AccessEntry(conversationId, document.id, entry, checkNotNull(document.getTimestamp("sharedAt")))
        }.sortedWith(compareByDescending<AccessEntry> { it.sharedAt }.thenBy { it.id }).also {
            check(uid() == owner)
        }
    }

    suspend fun share(conversationId: String, entry: SharedEntry) {
        val owner = uid()
        val current = pairing.prepareEntrySharing(conversationId)
        check(current.conversationId == conversationId && conversationId == "$owner:${current.partnerUid}")
        require(!entry.isExcerpt || (entry.title.isEmpty() && entry.body.isNotBlank()))
        val plain = JSONObject().put("id", entry.id).put("type", entry.type.name)
            .apply { if (entry.isExcerpt) put("excerpt", true) }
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
        val owner = uid()
        checkOwnerConversation(owner, conversationId)
        val reference = entries(conversationId, owner).document(entryId)
        firestore.runTransaction { transaction -> transaction.delete(reference) }.await()
    }

    /** Remove precisely the versions the owner reviewed. Missing copies have already been removed. */
    suspend fun unshareSelected(conversationId: String, selected: List<AccessEntry>) {
        val owner = uid()
        checkOwnerConversation(owner, conversationId)
        require(selected.size in 1..MAX_REVOKE_SELECTION)
        require(selected.all { it.conversationId == conversationId && it.id.isNotBlank() && '/' !in it.id })
        require(selected.map { it.id }.distinct().size == selected.size)
        val collection = entries(conversationId, owner)
        firestore.runTransaction { transaction ->
            // Firestore requires all reads before writes. A concurrent reshare retries the
            // transaction against the new timestamp and leaves the entire selection untouched.
            val matching = selected.mapNotNull { reviewed ->
                val ref = collection.document(reviewed.id)
                val current = transaction.get(ref)
                if (!current.exists()) return@mapNotNull null
                check(current.getTimestamp("sharedAt") == reviewed.sharedAt) { "Sharing changed. Review this contact again." }
                ref
            }
            matching.forEach { transaction.delete(it) }
        }.await()
    }

    private fun checkOwnerConversation(owner: String, conversationId: String) {
        require(conversationId.startsWith("$owner:") && conversationId.length > owner.length + 1 && '/' !in conversationId)
    }

    private suspend fun decode(conversationId: String, doc: DocumentSnapshot): SharedEntry = withContext(Dispatchers.Default) {
        val decoded = JSONObject(cipher.decrypt(conversationId, checkNotNull(doc.getString("body"))))
        check(decoded.getString("id") == doc.id)
        SharedEntry(doc.id, NoteType.valueOf(decoded.getString("type")),
            decoded.getString("title"), decoded.getString("body"), decoded.optBoolean("excerpt", false))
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
                decode(conversationId, doc)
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
                trySend(error == null && data != null && !data.metadata.isFromCache && !data.metadata.hasPendingWrites() &&
                    data.getString("status") == "accepted" && data.getString("survivorUid") == ownerUid &&
                    data.getString("trustedUid") == recipient)
            }
        awaitClose { registration.remove() }
    }

    companion object {
        const val MAX_REVOKE_SELECTION = 50
    }
}
