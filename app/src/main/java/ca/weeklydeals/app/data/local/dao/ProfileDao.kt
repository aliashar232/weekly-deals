package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import ca.weeklydeals.app.data.local.entity.ProfileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profile WHERE id = 'me'")
    fun observe(): Flow<ProfileEntity?>

    @Upsert
    suspend fun upsert(profile: ProfileEntity)

    @Query("SELECT * FROM profile WHERE id = 'me'")
    suspend fun get(): ProfileEntity?
}
