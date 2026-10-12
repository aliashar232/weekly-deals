package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.remote.dto.MessageDto
import ca.weeklydeals.app.data.repository.MessageRepository
import ca.weeklydeals.app.data.local.entity.MessageEntity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Encrypts and decrypts chat text with the key shared by members of a conversation.
 * Implementations must obtain a conversation-specific shared key; a device-local vault key is
 * not suitable because another member would not be able to decrypt the message.
 */
interface ConversationMessageCipher {
    suspend fun encrypt(remoteConversationId: String, plaintext: String): String
    suspend fun decrypt(remoteConversationId: String, ciphertext: String): String
}

/** Firestore transport for append-only, ciphertext-only chat messages. */
class FirebaseMessageDataSource(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val cipher: ConversationMessageCipher,
) {
    /**
     * Listens to the server-created conversation and writes decrypted messages into the
     * SQLCipher-backed local repository. The returned registration must be removed when the
     * unlocked chat screen is left.
     */
    fun listen(
        remoteConversationId: String,
        localConversationId: String,
        repository: MessageRepository,
        scope: CoroutineScope,
        onError: (Throwable) -> Unit,
    ): ListenerRegistration {
        require(remoteConversationId.isNotBlank()) { "Remote conversation ID is blank" }
        require(localConversationId.isNotBlank()) { "Local conversation ID is blank" }

        return firestore.collection(FirestorePaths.CONVERSATIONS)
            .document(remoteConversationId)
            .collection(FirestorePaths.MESSAGES)
            .orderBy("sentAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                val currentUid = auth.currentUser?.uid
                if (currentUid == null) {
                    onError(IllegalStateException("Sign in to receive messages."))
                    return@addSnapshotListener
                }

                snapshot?.documentChanges?.forEach { change ->
                    val document = change.document
                    // Optimistic local writes do not confirm server acceptance or delivery.
                    if (document.metadata.hasPendingWrites()) return@forEach
                    val dto = document.toObject(MessageDto::class.java)
                    val sentAt = document.getTimestamp("sentAt")?.toDate()?.time
                    if (dto.senderUid.isBlank() || dto.body.isBlank() || sentAt == null) return@forEach

                    scope.launch {
                        try {
                            val plaintext = withContext(Dispatchers.IO) {
                                cipher.decrypt(remoteConversationId, dto.body)
                            }
                            repository.receiveRemote(
                                conversationId = localConversationId,
                                id = document.id,
                                body = plaintext,
                                sentAt = sentAt,
                                outgoing = dto.senderUid == currentUid,
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            // Never log message text or ciphertext; report only the failure to UI.
                            onError(failure)
                        }
                    }
                }
            }
    }

    /** Writes an encrypted outgoing message using its local ID as the immutable Firestore ID. */
    suspend fun send(remoteConversationId: String, message: MessageEntity) {
        require(remoteConversationId.isNotBlank()) { "Remote conversation ID is blank" }
        val uid = auth.currentUser?.uid ?: throw IllegalStateException("Sign in to send messages.")
        val ciphertext = withContext(Dispatchers.IO) {
            cipher.encrypt(remoteConversationId, message.body)
        }
        val payload = mapOf(
            "senderUid" to uid,
            "body" to ciphertext,
            "sentAt" to FieldValue.serverTimestamp(),
        )
        firestore.collection(FirestorePaths.CONVERSATIONS)
            .document(remoteConversationId)
            .collection(FirestorePaths.MESSAGES)
            .document(message.id)
            .set(payload)
            .await()
    }
}
