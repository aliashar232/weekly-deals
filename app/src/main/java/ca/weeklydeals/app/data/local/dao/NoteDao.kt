package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.local.entity.NotePhotoEntity
import ca.weeklydeals.app.data.local.entity.NotePhotoMetadata
import kotlinx.coroutines.flow.Flow

data class NoteExportSnapshot(val entries: List<NoteEntity>, val photos: List<NotePhotoMetadata>)

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE createdAt >= :start AND createdAt < :end AND type IN (:types) ORDER BY createdAt, id")
    suspend fun exportEntries(start: Long, end: Long, types: List<ca.weeklydeals.app.data.local.entity.NoteType>): List<NoteEntity>

    @Query("SELECT p.id, p.noteId, p.mimeType, p.createdAt FROM note_photos p INNER JOIN notes n ON n.id = p.noteId WHERE n.createdAt >= :start AND n.createdAt < :end AND n.type IN (:types) ORDER BY p.createdAt, p.id")
    suspend fun exportPhotos(start: Long, end: Long, types: List<ca.weeklydeals.app.data.local.entity.NoteType>): List<NotePhotoMetadata>

    /** One consistent text/attachment selection, without loading every photo blob into memory. */
    @Transaction
    suspend fun exportSnapshot(start: Long, end: Long, types: List<ca.weeklydeals.app.data.local.entity.NoteType>): NoteExportSnapshot =
        NoteExportSnapshot(exportEntries(start, end, types), exportPhotos(start, end, types))

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun restoreMissing(rows: List<NoteEntity>): List<Long>

    @Query("SELECT * FROM notes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY createdAt ASC, id ASC")
    suspend fun getAllChronological(): List<NoteEntity>

    @Query("SELECT originalHash FROM notes ORDER BY createdAt DESC, id DESC LIMIT 1")
    suspend fun latestOriginalHash(): String?

    @Query("SELECT * FROM notes WHERE id = :id")
    fun observeById(id: String): Flow<NoteEntity?>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun get(id: String): NoteEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(note: NoteEntity): Long

    /**
     * The only edit path for a note: changes `title`, `body`, `updatedAt`, `editedAtIso`, and
     * `chainHash`. The creation timestamp and `originalHash` are set once on insert and never
     * overwritten (backlog #27, #93), so there is deliberately no `@Update`/`@Upsert` for [NoteEntity].
     */
    @Query(
        "UPDATE notes SET title = :title, body = :body, updatedAt = :updatedAt, " +
            "editedAtIso = :editedAtIso, chainHash = :chainHash WHERE id = :id",
    )
    suspend fun updateContent(
        id: String,
        title: String,
        body: String,
        updatedAt: Long,
        editedAtIso: String,
        chainHash: String,
    )

    @Query("UPDATE notes SET shared = :shared WHERE id = :id")
    suspend fun setShared(id: String, shared: Boolean)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT id, noteId, mimeType, createdAt FROM note_photos ORDER BY createdAt")
    fun observePhotoMetadata(): Flow<List<NotePhotoMetadata>>

    @Query("SELECT * FROM note_photos WHERE id = :id")
    suspend fun getPhoto(id: String): NotePhotoEntity?

    @Query("SELECT COUNT(*) FROM note_photos WHERE noteId = :noteId")
    suspend fun photoCount(noteId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPhotos(photos: List<NotePhotoEntity>)

    @Transaction
    suspend fun insertNoteWithPhotos(note: NoteEntity, photos: List<NotePhotoEntity>) {
        require(photos.size <= 4) { "A note can have at most four photos." }
        insert(note)
        if (photos.isNotEmpty()) insertPhotos(photos)
    }

    @Transaction
    suspend fun updateNoteWithPhotos(
        id: String,
        title: String,
        body: String,
        updatedAt: Long,
        editedAtIso: String,
        chainHash: String,
        photos: List<NotePhotoEntity>,
    ) {
        require(get(id) != null) { "Note does not exist." }
        require(photoCount(id) + photos.size <= 4) { "A note can have at most four photos." }
        updateContent(id, title, body, updatedAt, editedAtIso, chainHash)
        if (photos.isNotEmpty()) insertPhotos(photos)
    }
}
