package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ca.weeklydeals.app.data.local.entity.UnlockAttemptEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UnlockAttemptDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun record(attempt: UnlockAttemptEntity)

    /** Blocking, for the unlock's background thread; all rows are written or none. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun recordAll(attempts: List<UnlockAttemptEntity>)

    /** The most recent 50 attempts, newest first. */
    @Query("SELECT * FROM unlock_attempts ORDER BY at DESC LIMIT 50")
    fun observeRecent(): Flow<List<UnlockAttemptEntity>>

    @Query("SELECT COUNT(*) FROM unlock_attempts WHERE success = 0 AND at >= :since")
    suspend fun failureCount(since: Long): Int

    @Query("DELETE FROM unlock_attempts")
    suspend fun clear()
}
