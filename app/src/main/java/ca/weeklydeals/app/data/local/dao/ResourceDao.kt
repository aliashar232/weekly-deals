package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.local.entity.ResourceEntity
import kotlinx.coroutines.flow.Flow

/** Raw access to resources. The DEFAULT-is-read-only rule is enforced in `ResourceRepository`. */
@Dao
interface ResourceDao {
    @Query("SELECT * FROM resources ORDER BY name ASC")
    fun observeAll(): Flow<List<ResourceEntity>>

    @Query("SELECT * FROM resources WHERE category = :category ORDER BY name ASC")
    fun observeByCategory(category: ResourceCategory): Flow<List<ResourceEntity>>

    @Query("SELECT * FROM resources WHERE id = :id")
    suspend fun get(id: String): ResourceEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(resource: ResourceEntity): Long

    @Update
    suspend fun update(resource: ResourceEntity): Int

    @Query("DELETE FROM resources WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM resources WHERE source = 'DEFAULT'")
    suspend fun defaultCount(): Int
}
