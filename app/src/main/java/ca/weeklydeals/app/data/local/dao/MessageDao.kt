package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import ca.weeklydeals.app.data.local.entity.DeliveryStatus
import ca.weeklydeals.app.data.local.entity.MessageEntity
import kotlinx.coroutines.flow.Flow

/** Abstract class (not interface) so it can host the archived-conversation guard. */
@Dao
abstract class MessageDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertInternal(message: MessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun upsertInternal(message: MessageEntity)

    @Query("SELECT archived FROM conversations WHERE id = :conversationId")
    protected abstract suspend fun archivedFlag(conversationId: String): Boolean?

    /**
     * Inserts [message] unless its conversation is archived. Archived conversations (#24) are
     * evidence and stay read-only, so this returns `0L` and inserts nothing for them.
     * Otherwise returns the new row id. This is the only insert path for messages.
     */
    @Transaction
    open suspend fun insertIfOpen(message: MessageEntity): Long {
        if (archivedFlag(message.conversationId) == true) return 0L
        return insertInternal(message)
    }

    /** Updates the local copy from an append-only remote message unless the thread is archived. */
    @Transaction
    open suspend fun upsertRemoteIfOpen(message: MessageEntity): Boolean {
        if (archivedFlag(message.conversationId) != false) return false
        upsertInternal(message)
        return true
    }

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY sentAt ASC")
    abstract fun observeFor(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY sentAt DESC LIMIT :limit")
    abstract fun observeRecent(limit: Int): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE id = :id")
    abstract suspend fun getById(id: String): MessageEntity?

    /** Delivery status may still change after archiving; message content never does. */
    @Query("UPDATE messages SET status = :status WHERE id = :id")
    abstract suspend fun setStatus(id: String, status: DeliveryStatus)

    @Query("SELECT COUNT(*) FROM messages WHERE conversationId = :conversationId")
    abstract suspend fun countFor(conversationId: String): Int

    /** Deletes messages of a conversation only while it is not archived (#24). */
    @Query(
        "DELETE FROM messages WHERE conversationId = :conversationId AND NOT EXISTS " +
            "(SELECT 1 FROM conversations WHERE id = :conversationId AND archived = 1)",
    )
    abstract suspend fun deleteFor(conversationId: String)
}
