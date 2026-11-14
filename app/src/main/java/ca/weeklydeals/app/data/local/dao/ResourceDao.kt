package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.local.entity.ResourceEntity
import kotlinx.coroutines.flow.Flow

/** Raw access to resources. The DEFAULT-is-read-only rule is enforced in `ResourceRepository`. */
@Dao
interface ResourceDao {
    @Query("SELECT * FROM resources ORDER BY name ASC")
    fun observeAll(): Flow<List<ResourceEntity>>

    @Query("SELECT * FROM resources WHERE source = :source ORDER BY name ASC")
    fun observeBySource(source: ca.weeklydeals.app.data.local.entity.ResourceSource): Flow<List<ResourceEntity>>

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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(resources: List<ResourceEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(resources: List<ResourceEntity>)

    @Query("DELETE FROM resources WHERE source = 'DEFAULT'")
    suspend fun deleteDefaults()

    @Transaction
    suspend fun seedMissingDefaults(resources: List<ResourceEntity>): Int {
        val inserted = insertMissing(resources).count { it != -1L }
        // Upgrade legacy bundled rows that had no website, without changing published details.
        resources.forEach { bundled ->
            val saved = get(bundled.id)
            if (saved?.source == ca.weeklydeals.app.data.local.entity.ResourceSource.DEFAULT &&
                saved.website.isNullOrBlank() && bundled.website != null &&
                saved.name == bundled.name && saved.phone == bundled.phone) {
                update(saved.copy(website = bundled.website))
            }
        }
        return inserted
    }
    /** Replace published defaults atomically, keeping all personal resources. */
    @Transaction
    suspend fun replaceDefaults(resources: List<ResourceEntity>) {
        resources.forEach { resource ->
            require(get(resource.id)?.source != ca.weeklydeals.app.data.local.entity.ResourceSource.USER) {
                "A default resource cannot overwrite a personal resource"
            }
        }
        deleteDefaults()
        insertAll(resources)
    }

    @Query("SELECT COUNT(*) FROM resources WHERE source = 'DEFAULT'")
    suspend fun defaultCount(): Int
}
