package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import ca.weeklydeals.app.data.local.entity.DocumentKeysetEntity
import kotlinx.coroutines.flow.Flow

/** Access to the single-row document keyset table; see `DocumentCipher`. */
@Dao
interface DocumentKeysetDao {
    @Query("SELECT * FROM document_keyset WHERE id = 1")
    fun observe(): Flow<DocumentKeysetEntity?>

    @Query("SELECT * FROM document_keyset WHERE id = 1")
    suspend fun get(): DocumentKeysetEntity?

    @Upsert
    suspend fun upsert(entity: DocumentKeysetEntity)

    /**
     * Inserts [entity] only if no keyset exists yet and returns -1 otherwise. `DocumentCipher`
     * creates the keyset through this so a racing first use can never overwrite a keyset that
     * already encrypts documents.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: DocumentKeysetEntity): Long
}
