package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ca.weeklydeals.app.data.local.entity.NoteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id")
    fun observeById(id: String): Flow<NoteEntity?>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun get(id: String): NoteEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(note: NoteEntity): Long

    /**
     * The only edit path for a note: changes `title`, `body` and `updatedAt`.
     * The creation timestamp is set once on insert and never overwritten (backlog #27),
     * so there is deliberately no `@Update`/`@Upsert` for [NoteEntity].
     */
    @Query("UPDATE notes SET title = :title, body = :body, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateContent(id: String, title: String, body: String, updatedAt: Long)

    @Query("UPDATE notes SET shared = :shared WHERE id = :id")
    suspend fun setShared(id: String, shared: Boolean)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun delete(id: String)
}
