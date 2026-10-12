package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import ca.weeklydeals.app.data.local.entity.LastLocationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LastLocationDao {
    /** Replaces the single last-location row (callers always pass `id = SINGLE_ROW_ID`). */
    @Upsert
    suspend fun upsert(location: LastLocationEntity)

    @Query("SELECT * FROM last_location WHERE id = ${LastLocationEntity.SINGLE_ROW_ID}")
    suspend fun get(): LastLocationEntity?

    @Query("SELECT * FROM last_location WHERE id = ${LastLocationEntity.SINGLE_ROW_ID}")
    fun observe(): Flow<LastLocationEntity?>

    @Query("DELETE FROM last_location")
    suspend fun clear()
}
