package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.notifications.InboxEntry
import ca.weeklydeals.app.data.notifications.InboxSource
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Reads `users/{uid}/inbox` (#7), which only the onMessageCreated function writes. The
 * listener runs only while a collector is active, i.e. while the real app is unlocked.
 */
class FirebaseInboxDataSource(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : InboxSource {

    override fun observe(): Flow<List<InboxEntry>> = callbackFlow {
        val uid = auth.currentUser?.uid ?: throw IllegalStateException("Sign in to receive updates.")
        val registration = firestore.collection(FirestorePaths.inbox(uid))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(LIMIT)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.documents.orEmpty().mapNotNull(::toEntry))
            }
        awaitClose { registration.remove() }
    }

    override suspend fun markRead(id: String) {
        val uid = auth.currentUser?.uid ?: return
        firestore.collection(FirestorePaths.inbox(uid)).document(id).update("read", true).await()
    }

    private fun toEntry(document: DocumentSnapshot): InboxEntry? {
        val type = document.getString("type") ?: return null
        return InboxEntry(
            id = document.id,
            type = type,
            conversationId = document.getString("conversationId"),
            // A just-written server timestamp is briefly null in the local snapshot.
            createdAt = document.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis(),
            read = document.getBoolean("read") ?: false,
        )
    }

    private companion object {
        const val LIMIT = 50L
    }
}
