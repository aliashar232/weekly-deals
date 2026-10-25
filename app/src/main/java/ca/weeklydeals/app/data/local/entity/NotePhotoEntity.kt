package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Photo bytes live in the SQLCipher-encrypted private database, never in cloud storage. */
@Entity(
    tableName = "note_photos",
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["noteId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("noteId")],
)
data class NotePhotoEntity(
    @PrimaryKey val id: String,
    val noteId: String,
    val mimeType: String,
    val bytes: ByteArray,
    val createdAt: Long,
)

/** Lightweight list projection so opening the journal does not load every photo blob. */
data class NotePhotoMetadata(
    val id: String,
    val noteId: String,
    val mimeType: String,
    val createdAt: Long,
)
