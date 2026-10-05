package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ca.weeklydeals.app.data.local.entity.ChatTurnEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatTurnDao {
    /** The most recent 200 turns, oldest first. */
    @Query("SELECT * FROM (SELECT * FROM chat_turns ORDER BY at DESC LIMIT 200) ORDER BY at ASC")
    fun observeRecent(): Flow<List<ChatTurnEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(turn: ChatTurnEntity)

    @Query("DELETE FROM chat_turns")
    suspend fun clear()
}
