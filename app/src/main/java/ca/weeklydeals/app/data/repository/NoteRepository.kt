package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.ChainVerification
import ca.weeklydeals.app.data.local.NoteHashChain
import ca.weeklydeals.app.data.local.dao.NoteDao
import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.local.entity.NotePhotoEntity
import ca.weeklydeals.app.data.local.entity.NotePhotoMetadata
import ca.weeklydeals.app.data.local.entity.NoteType
import java.util.UUID
import kotlinx.coroutines.flow.Flow

data class NotePhotoInput(
    val id: String,
    val mimeType: String,
    val bytes: ByteArray,
)

/** Journal notes and security events (design doc 3.3.3.c, backlog #27). */
public class NoteRepository(
    private val noteDao: NoteDao,
    private val clock: Clock = System::currentTimeMillis,
) {
    suspend fun restoreMissing(rows: List<NoteEntity>): Int =
        noteDao.restoreMissing(rows.map { it.copy(shared = false) }).count { it != -1L }

    public fun observeAll(): Flow<List<NoteEntity>> = noteDao.observeAll()

    public fun observe(id: String): Flow<NoteEntity?> = noteDao.observeById(id)

    public fun observePhotoMetadata(): Flow<List<NotePhotoMetadata>> = noteDao.observePhotoMetadata()

    public suspend fun get(id: String): NoteEntity? = noteDao.get(id)

    /** Inclusive start, exclusive end; creation dates are never replaced by export time. */
    public suspend fun exportSnapshot(start: Long, end: Long, types: Set<NoteType>): ca.weeklydeals.app.data.local.dao.NoteExportSnapshot {
        require(start < end && types.isNotEmpty())
        return noteDao.exportSnapshot(start, end, types.toList())
    }

    /** Verifies the hash chain across all stored entries in creation order (#93). */
    public suspend fun verifyChain(): ChainVerification =
        NoteHashChain.verifyChain(noteDao.getAllChronological())

    /** Creates a note whose creation and update times come from one clock read. */
    public suspend fun create(
        type: NoteType = NoteType.NOTE,
        title: String = "",
        body: String,
    ): NoteEntity {
        val now = clock()
        val createdAtIso = NoteHashChain.formatIso(now)
        val previousHash = noteDao.latestOriginalHash()?.ifEmpty { null } ?: NoteHashChain.GENESIS_HASH
        val canonical = NoteHashChain.canonicalContent(type, title, body)
        val hash = NoteHashChain.computeHash(createdAtIso, previousHash, canonical)
        val note = NoteEntity(
            id = UUID.randomUUID().toString(),
            type = type,
            title = title,
            body = body,
            createdAt = now,
            updatedAt = now,
            createdAtIso = createdAtIso,
            previousChainHash = previousHash,
            originalHash = hash,
            chainHash = hash,
            editedAtIso = null,
        )
        noteDao.insert(note)
        return note
    }

    /**
     * Changes a note's title and body and stamps a new update time. The creation timestamp and
     * original chain hash are never overwritten (backlog #27, #93), so this goes through
     * `NoteDao.updateContent` only. Returns the stored note, or null if [id] does not exist.
     */
    public suspend fun edit(id: String, title: String, body: String): NoteEntity? {
        val existing = noteDao.get(id) ?: return null
        val now = clock()
        val editedAtIso = NoteHashChain.formatIso(now)
        val anchorHash = existing.originalHash.ifEmpty { existing.chainHash }
        val canonical = NoteHashChain.canonicalContent(existing.type, title, body)
        val newChainHash = NoteHashChain.computeHash(editedAtIso, anchorHash, canonical)
        noteDao.updateContent(id, title, body, now, editedAtIso, newChainHash)
        return noteDao.get(id)
    }

    /** Saves note text and any selected images in one Room transaction. */
    public suspend fun saveWithPhotos(
        id: String?,
        type: NoteType,
        title: String,
        body: String,
        photos: List<NotePhotoInput>,
    ): NoteEntity {
        val copiedBytes = mutableListOf<ByteArray>()
        try {
            require(photos.size <= MAX_PHOTOS_PER_NOTE) { "A note can have at most four photos." }
            require(photos.isEmpty() || type == NoteType.NOTE) { "Photos can only be attached to notes." }
            require(photos.map(NotePhotoInput::id).distinct().size == photos.size) { "Duplicate photo selection." }
            photos.forEach { photo ->
                require(photo.id.isNotBlank()) { "Invalid photo id." }
                require(photo.mimeType == JPEG_MIME_TYPE) { "Only compressed JPEG photos are supported." }
                require(photo.bytes.size in 1..MAX_PHOTO_BYTES) { "Each photo must be smaller than 2 MB." }
            }

            val now = clock()
            val note = if (id == null) {
                val createdAtIso = NoteHashChain.formatIso(now)
                val previousHash = noteDao.latestOriginalHash()?.ifEmpty { null } ?: NoteHashChain.GENESIS_HASH
                val canonical = NoteHashChain.canonicalContent(type, title, body)
                val hash = NoteHashChain.computeHash(createdAtIso, previousHash, canonical)
                NoteEntity(
                    id = UUID.randomUUID().toString(),
                    type = type,
                    title = title,
                    body = body,
                    createdAt = now,
                    updatedAt = now,
                    createdAtIso = createdAtIso,
                    previousChainHash = previousHash,
                    originalHash = hash,
                    chainHash = hash,
                    editedAtIso = null,
                )
            } else {
                val existing = checkNotNull(noteDao.get(id)) { "Note does not exist." }
                val editedAtIso = NoteHashChain.formatIso(now)
                val anchorHash = existing.originalHash.ifEmpty { existing.chainHash }
                val canonical = NoteHashChain.canonicalContent(existing.type, title, body)
                val newChainHash = NoteHashChain.computeHash(editedAtIso, anchorHash, canonical)
                existing.copy(
                    title = title,
                    body = body,
                    updatedAt = now,
                    editedAtIso = editedAtIso,
                    chainHash = newChainHash,
                )
            }
            val rows = photos.map { photo ->
                val bytes = photo.bytes.copyOf().also(copiedBytes::add)
                NotePhotoEntity(
                    id = photo.id,
                    noteId = note.id,
                    mimeType = photo.mimeType,
                    bytes = bytes,
                    createdAt = now,
                )
            }
            if (id == null) {
                noteDao.insertNoteWithPhotos(note, rows)
            } else {
                noteDao.updateNoteWithPhotos(
                    note.id,
                    note.title,
                    note.body,
                    note.updatedAt,
                    checkNotNull(note.editedAtIso),
                    note.chainHash,
                    rows,
                )
            }
            return checkNotNull(noteDao.get(note.id))
        } finally {
            photos.forEach { it.bytes.fill(0) }
            copiedBytes.forEach { it.fill(0) }
        }
    }

    /** Returns photo bytes only for the selected image; callers should zero them after display. */
    public suspend fun getPhoto(id: String): NotePhotoEntity? = noteDao.getPhoto(id)

    public suspend fun setShared(id: String, shared: Boolean): Unit = noteDao.setShared(id, shared)

    public suspend fun delete(id: String): Unit = noteDao.delete(id)

    public companion object {
        public const val MAX_PHOTOS_PER_NOTE: Int = 4
        public const val MAX_PHOTO_BYTES: Int = 2 * 1024 * 1024
        public const val JPEG_MIME_TYPE: String = "image/jpeg"
    }
}
