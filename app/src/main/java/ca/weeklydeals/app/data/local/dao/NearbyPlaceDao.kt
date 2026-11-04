package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import ca.weeklydeals.app.data.local.entity.NearbyPlaceEntity

@Dao
interface NearbyPlaceDao {
    @Query("SELECT * FROM nearby_places ORDER BY position")
    suspend fun getAll(): List<NearbyPlaceEntity>

    @Insert
    suspend fun insertAll(places: List<NearbyPlaceEntity>)

    @Query("DELETE FROM nearby_places")
    suspend fun clear()

    /** Swaps the cached search for [places] in one transaction: only the last search is kept. */
    @Transaction
    suspend fun replaceAll(places: List<NearbyPlaceEntity>) {
        clear()
        insertAll(places)
    }
}
