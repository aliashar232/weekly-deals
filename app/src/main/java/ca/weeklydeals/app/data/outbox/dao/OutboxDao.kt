package ca.weeklydeals.app.data.outbox.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ca.weeklydeals.app.data.outbox.entity.OutboxItem
import kotlinx.coroutines.flow.Flow

@Dao
interface OutboxDao {

    /**
     * Pending items that are due at [now]. SOS alerts always come first, then
     * their compact satellite copies (47.2), then everything else by due time.
     */
    @Query(
        "SELECT * FROM outbox_items " +
            "WHERE status = 'PENDING' AND nextAttemptAt <= :now " +
            // SOS first: SOS rows sort as 0, so an alert is never stuck behind a
            // backlog of messages. The satellite copy follows its full SOS, which
            // carries medical details the compact copy cannot.
            "ORDER BY CASE kind WHEN 'SOS' THEN 0 WHEN 'SATELLITE_SOS' THEN 1 ELSE 2 END, nextAttemptAt ASC " +
            "LIMIT :limit",
    )
    suspend fun nextBatch(now: Long, limit: Int = 50): List<OutboxItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: OutboxItem)

    @Query("DELETE FROM outbox_items WHERE clientId = :clientId")
    suspend fun delete(clientId: String)

    @Query(
        "UPDATE outbox_items SET attempts = :attempts, nextAttemptAt = :nextAttemptAt " +
            "WHERE clientId = :clientId",
    )
    suspend fun reschedule(clientId: String, attempts: Int, nextAttemptAt: Long)

    @Query("UPDATE outbox_items SET status = 'FAILED' WHERE clientId = :clientId")
    suspend fun markFailed(clientId: String)

    @Query("SELECT * FROM outbox_items WHERE clientId = :clientId")
    suspend fun get(clientId: String): OutboxItem?

    @Query("SELECT COUNT(*) FROM outbox_items")
    suspend fun count(): Int

    /** Items still waiting to be delivered, due now or later; FAILED rows excluded. */
    @Query("SELECT COUNT(*) FROM outbox_items WHERE status = 'PENDING'")
    suspend fun pendingCount(): Int

    /** When the next PENDING item is due, or null when nothing is waiting. */
    @Query("SELECT MIN(nextAttemptAt) FROM outbox_items WHERE status = 'PENDING'")
    suspend fun nextDueAt(): Long?

    /** Emits the item, then null once it is delivered and deleted. */
    @Query("SELECT * FROM outbox_items WHERE clientId = :clientId")
    fun observe(clientId: String): Flow<OutboxItem?>

    /** Items of [kind] (an [ca.weeklydeals.app.data.outbox.entity.OutboxKind] name) the server refused. */
    @Query("SELECT * FROM outbox_items WHERE status = 'FAILED' AND kind = :kind")
    suspend fun failed(kind: String): List<OutboxItem>

    @Query("DELETE FROM outbox_items WHERE status = 'FAILED' AND kind = :kind")
    suspend fun deleteFailed(kind: String)

    @Query("DELETE FROM outbox_items")
    suspend fun clear()
}
