package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.remote.dto.MessageDto
import ca.weeklydeals.app.data.repository.MessageRepository
import ca.weeklydeals.app.data.local.entity.MessageEntity
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.util.Date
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

/**
 * Writes chat messages that are already encrypted; what the outbox worker uses (backlog 22.3).
 * The message ID is the document ID, so writing the same message twice can never add a copy.
 */
interface EncryptedMessageWriter {
    /**
     * Writes [ciphertext] as [messageId] in [remoteConversationId], as the signed-in account.
     * A disappearing message (#18) passes [expiresAt] (epoch millis) so the server can delete it.
     */
    suspend fun write(remoteConversationId: String, messageId: String, ciphertext: String, expiresAt: Long? = null)

    /** True when [messageId] is already on the server, written by [senderUid]. */
    suspend fun exists(remoteConversationId: String, messageId: String, senderUid: String): Boolean
}

/** Firestore transport for append-only, ciphertext-only chat messages. */
class FirebaseMessageDataSource(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val cipher: ConversationMessageCipher,
) : EncryptedMessageWriter {
    /**
     * Listens to the paired conversation and writes decrypted messages into the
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
                            val payload = withContext(Dispatchers.IO) {
                                EncryptedMessagePayload.decode(cipher.decrypt(remoteConversationId, dto.body))
                            }
                            repository.receiveRemote(
                                conversationId = localConversationId,
                                id = document.id,
                                body = payload.body,
                                sentAt = sentAt,
                                outgoing = dto.senderUid == currentUid,
                                expiresAt = payload.expiresAt,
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

    /** Encrypts [message] for [remoteConversationId]; the outbox stores only this ciphertext. */
    suspend fun encrypt(remoteConversationId: String, message: MessageEntity): String {
        require(remoteConversationId.isNotBlank()) { "Remote conversation ID is blank" }
        return withContext(Dispatchers.IO) {
            cipher.encrypt(remoteConversationId, EncryptedMessagePayload(message.body, message.expiresAt).encode())
        }
    }

    /**
     * Writes an encrypted outgoing message using its local ID as the immutable Firestore ID.
     *
     * The expiry inside the ciphertext is for the paired phones. A disappearing message also
     * carries a plain `expiresAt` timestamp, the one thing the server can read, so the cloud copy
     * is deleted too (backlog 18.2). Messages without a timer never get one and stay as evidence.
     */
    override suspend fun write(remoteConversationId: String, messageId: String, ciphertext: String, expiresAt: Long?) {
        val uid = auth.currentUser?.uid ?: throw IllegalStateException("Sign in to send messages.")
        val payload = buildMap<String, Any> {
            put("senderUid", uid)
            put("body", ciphertext)
            put("sentAt", FieldValue.serverTimestamp())
            expiresAt?.let { put("expiresAt", Timestamp(Date(it))) }
        }
        messageRef(remoteConversationId, messageId).set(payload).await()
    }

    override suspend fun exists(remoteConversationId: String, messageId: String, senderUid: String): Boolean {
        val snapshot = messageRef(remoteConversationId, messageId).get(Source.SERVER).await()
        return snapshot.exists() && snapshot.getString("senderUid") == senderUid
    }

    private fun messageRef(remoteConversationId: String, messageId: String) =
        firestore.collection(FirestorePaths.CONVERSATIONS)
            .document(remoteConversationId)
            .collection(FirestorePaths.MESSAGES)
            .document(messageId)
}
