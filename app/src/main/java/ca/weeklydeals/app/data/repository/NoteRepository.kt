package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.dao.NoteDao
import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.local.entity.NoteType
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** Journal notes and security events (design doc 3.3.3.c, backlog #27). */
public class NoteRepository(
    private val noteDao: NoteDao,
    private val clock: Clock = System::currentTimeMillis,
) {
    public fun observeAll(): Flow<List<NoteEntity>> = noteDao.observeAll()

    public fun observe(id: String): Flow<NoteEntity?> = noteDao.observeById(id)

    public suspend fun get(id: String): NoteEntity? = noteDao.get(id)

    /** Creates a note whose creation and update times come from one clock read. */
    public suspend fun create(
        type: NoteType = NoteType.NOTE,
        title: String = "",
        body: String,
    ): NoteEntity {
        val now = clock()
        val note = NoteEntity(
            id = UUID.randomUUID().toString(),
            type = type,
            title = title,
            body = body,
            createdAt = now,
            updatedAt = now,
        )
        noteDao.insert(note)
        return note
    }

    /**
     * Changes a note's title and body and stamps a new update time. The creation timestamp is
     * evidence and is never overwritten (backlog #27), so this goes through
     * `NoteDao.updateContent` only. Returns the stored note, or null if [id] does not exist.
     */
    public suspend fun edit(id: String, title: String, body: String): NoteEntity? {
        noteDao.updateContent(id, title, body, clock())
        return noteDao.get(id)
    }

    public suspend fun setShared(id: String, shared: Boolean): Unit = noteDao.setShared(id, shared)

    public suspend fun delete(id: String): Unit = noteDao.delete(id)
}
