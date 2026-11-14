package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.Update
import ca.weeklydeals.app.data.local.entity.ContactEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY priority ASC, name ASC")
    fun observeAll(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE id = :id")
    fun observeById(id: String): Flow<ContactEntity?>

    @Query("SELECT * FROM contacts WHERE id = :id")
    suspend fun get(id: String): ContactEntity?

    @Upsert
    suspend fun upsert(contact: ContactEntity)

    @Update
    suspend fun updateExisting(contact: ContactEntity): Int

    @Query("DELETE FROM contacts WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE contacts SET pairedUid = :pairedUid WHERE id = :id")
    suspend fun setPairedUid(id: String, pairedUid: String?)

    @Query("SELECT * FROM contacts WHERE sosRecipient = 1 ORDER BY priority ASC, name ASC")
    suspend fun sosRecipients(): List<ContactEntity>

    @Query("UPDATE contacts SET priority = :priority WHERE id = :id")
    suspend fun setPriority(id: String, priority: Int)

    /** Assign 0-based priorities in the given order, atomically. */
    @Transaction
    suspend fun reorder(ids: List<String>) {
        ids.forEachIndexed { index, id -> setPriority(id, index) }
    }
}
