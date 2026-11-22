package ca.weeklydeals.app.data.remote

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class PairedPlan(val text: String = "", val suggestion: String = "", val revision: Long = 0)

class PairedPlans(private val db: FirebaseFirestore, private val cipher: ConversationMessageCipher,
    private val pairing: FirebasePairingDataSource) {
    private fun ref(pair: String) = db.collection("conversations").document(pair).collection("sharedPlan").document("current")
    fun observe(pair: String) = callbackFlow {
        val sub = ref(pair).addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null) close(error) else trySend(snap?.takeUnless { it.metadata.isFromCache || it.metadata.hasPendingWrites() })
        }
        awaitClose { sub.remove() }
    }.map { snap ->
        if (snap == null) return@map null
        if (!snap.exists()) return@map PairedPlan()
        pairing.prepareEntrySharing(pair)
        val suggestion = snap.getString("proposal").orEmpty()
        PairedPlan(cipher.decrypt(pair, checkNotNull(snap.getString("text"))),
            if (suggestion.isEmpty()) "" else cipher.decrypt(pair, suggestion), checkNotNull(snap.getLong("revision")))
    }

    suspend fun change(pair: String, previous: PairedPlan, action: String, draft: String) {
        val body = if (action in setOf("write","suggest")) {
            require(draft.trim().length in 1..480)
            pairing.prepareEntrySharing(pair)
            cipher.encrypt(pair, draft.trim())
        } else ""
        val ref = ref(pair)
        db.runTransaction { tx ->
            val snap = tx.get(ref)
            check((snap.getLong("revision") ?: 0) == previous.revision)
            val current = snap.getString("text").orEmpty()
            val proposed = snap.getString("proposal").orEmpty()
            val text = when (action) {
                "write" -> body
                "accept" -> proposed.also { check(it.isNotEmpty()) }
                "decline","suggest" -> current
                else -> error("Unknown plan action")
            }
            tx.set(ref, mapOf("text" to text, "proposal" to if (action == "suggest") body else "",
                "revision" to previous.revision + 1))
        }.await()
    }
}
