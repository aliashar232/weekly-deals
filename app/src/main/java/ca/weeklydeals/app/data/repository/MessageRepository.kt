package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.dao.ConversationDao
import ca.weeklydeals.app.data.local.dao.MessageDao
import ca.weeklydeals.app.data.local.entity.ConversationEntity
import ca.weeklydeals.app.data.local.entity.ConversationKind
import ca.weeklydeals.app.data.local.entity.DeliveryStatus
import ca.weeklydeals.app.data.local.entity.MessageEntity
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/**
 * Conversation threads and their messages (design doc 3.3.3.c, backlog #24).
 *
 * Message bodies are encrypted at rest by SQLCipher and, on the wire, with a conversation key
 * derived from paired devices' ECDH keys before they are written to Firestore (`MessageDto.body`).
 * An archived thread is evidence: [send] silently
 * no-ops on it (returns null) and the caller keeps the cover app's ordinary behaviour.
 */
public class MessageRepository(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val clock: Clock = System::currentTimeMillis,
) {
    public fun observeThreads(): Flow<List<ConversationEntity>> = conversationDao.observeAll()

    public fun observeArchived(): Flow<List<ConversationEntity>> = conversationDao.observeArchived()

    public fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        messageDao.observeFor(conversationId)

    /** Returns the open thread of [kind], creating it if there is none. */
    public suspend fun thread(kind: ConversationKind): ConversationEntity =
        conversationDao.getOrCreate(kind)

    /** Opens the local encrypted thread associated with an accepted Firebase conversation. */
    public suspend fun remoteThread(remoteConversationId: String): ConversationEntity? =
        conversationDao.getOrCreateRemote(remoteConversationId)

    /** Returns the open anonymous support thread (#34), creating it if there is none. */
    public suspend fun supportThread(): ConversationEntity =
        conversationDao.getOrCreate(ConversationKind.ANONYMOUS_SUPPORT)

    /** Records the server id ([remoteId], e.g. the support case id) of a local thread. */
    public suspend fun linkRemote(conversationId: String, remoteId: String): Unit =
        conversationDao.setRemoteId(conversationId, remoteId)

    /**
     * Stores a PENDING message with the trimmed [body]. A blank body throws
     * [IllegalArgumentException]. Returns null, and stores nothing, when the thread is archived.
     * A disappearing message (#18) passes [expiresAt]; [MessageExpiry] deletes it then.
     */
    public suspend fun send(
        conversationId: String,
        body: String,
        outgoing: Boolean = true,
        expiresAt: Long? = null,
    ): MessageEntity? = sendWithId(conversationId, body, UUID.randomUUID().toString(), expiresAt, outgoing)

    /** Voice notes use the same ID for the message and its encrypted object. */
    internal suspend fun sendWithId(
        conversationId: String,
        body: String,
        messageId: String,
        expiresAt: Long?,
        outgoing: Boolean = true,
    ): MessageEntity? {
        val text = body.trim()
        require(text.isNotEmpty()) { "Message body is blank" }
        val message = MessageEntity(
            id = messageId,
            conversationId = conversationId,
            outgoing = outgoing,
            body = text,
            sentAt = clock(),
            status = DeliveryStatus.PENDING,
            expiresAt = expiresAt,
        )
        return if (messageDao.insertIfOpen(message) == 0L) null else message
    }

    /**
     * Stores a decrypted Firestore message in the encrypted local database. Remote message IDs
     * are stable document IDs, so listener replays safely update the same local row.
     *
     * A disappearing message (#18) that has already expired is not stored: the server copy can
     * outlive its expiry for a while, and a replay must not bring back what the phone deleted.
     */
    public suspend fun receiveRemote(
        conversationId: String,
        id: String,
        body: String,
        sentAt: Long,
        outgoing: Boolean,
        expiresAt: Long? = null,
    ): Boolean {
        val text = body.trim()
        require(id.isNotBlank()) { "Message ID is blank" }
        require(text.isNotEmpty()) { "Message body is blank" }
        if (expiresAt != null && expiresAt <= clock()) return false
        return messageDao.upsertRemoteIfOpen(
            MessageEntity(
                id = id,
                conversationId = conversationId,
                outgoing = outgoing,
                body = text,
                sentAt = sentAt,
                status = DeliveryStatus.SENT,
                expiresAt = expiresAt,
            ),
        )
    }

    public suspend fun getMessage(id: String): MessageEntity? = messageDao.getById(id)
    public suspend fun canSend(id: String): Boolean = conversationDao.get(id)?.archived == false
    public suspend fun markUploading(id: String): Unit = messageDao.setStatus(id, DeliveryStatus.UPLOADING)
    public suspend fun markPending(id: String): Unit = messageDao.setStatus(id, DeliveryStatus.PENDING)

    public suspend fun markSent(id: String): Unit = messageDao.setStatus(id, DeliveryStatus.SENT)

    public suspend fun markFailed(id: String): Unit = messageDao.setStatus(id, DeliveryStatus.FAILED)

    /** Freezes the thread as read-only evidence (#24). */
    public suspend fun archive(conversationId: String): Unit =
        conversationDao.setArchived(conversationId, true)

    public suspend fun deleteArchived(conversationId: String): Unit = conversationDao.deleteArchived(conversationId)
}
