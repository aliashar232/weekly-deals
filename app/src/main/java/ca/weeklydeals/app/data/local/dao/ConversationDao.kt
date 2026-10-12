package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import ca.weeklydeals.app.data.local.entity.ConversationEntity
import ca.weeklydeals.app.data.local.entity.ConversationKind
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** Abstract class (not interface) so [getOrCreate] can run as one transaction. */
@Dao
abstract class ConversationDao {
    @Query("SELECT * FROM conversations")
    abstract fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE kind = :kind")
    abstract fun observeByKind(kind: ConversationKind): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    abstract suspend fun get(id: String): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE archived = 1")
    abstract fun observeArchived(): Flow<List<ConversationEntity>>

    /** Archiving (#24) freezes a conversation; see `MessageDao.insertIfOpen`. */
    @Query("UPDATE conversations SET archived = :archived WHERE id = :id")
    abstract suspend fun setArchived(id: String, archived: Boolean)

    /** Links a local thread to its server-side id, e.g. the support case id (#34). */
    @Query("UPDATE conversations SET remoteId = :remoteId WHERE id = :id")
    abstract suspend fun setRemoteId(id: String, remoteId: String)

    @Query("SELECT * FROM conversations WHERE kind = :kind AND archived = 0 LIMIT 1")
    protected abstract suspend fun findOpen(kind: ConversationKind): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE id = :remoteId LIMIT 1")
    protected abstract suspend fun findRemote(remoteId: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insert(conversation: ConversationEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertRemote(conversation: ConversationEntity): Long

    /**
     * Returns the existing non-archived conversation of [kind], or inserts a new one with a
     * random UUID id and [remoteId]. An existing conversation's `remoteId` is not changed.
     */
    @Transaction
    open suspend fun getOrCreate(kind: ConversationKind, remoteId: String? = null): ConversationEntity {
        findOpen(kind)?.let { return it }
        val created = ConversationEntity(
            id = UUID.randomUUID().toString(),
            kind = kind,
            remoteId = remoteId,
        )
        insert(created)
        return created
    }

    /** Uses the server id as the local id, making an accepted pairing stable across installs. */
    @Transaction
    open suspend fun getOrCreateRemote(remoteId: String): ConversationEntity {
        require(remoteId.isNotBlank()) { "Remote conversation ID is blank" }
        findRemote(remoteId)?.let { return it }
        insertRemote(
            ConversationEntity(
                id = remoteId,
                kind = ConversationKind.TRUSTED,
                remoteId = remoteId,
            ),
        )
        return checkNotNull(findRemote(remoteId)) { "Remote conversation was not stored" }
    }
}
