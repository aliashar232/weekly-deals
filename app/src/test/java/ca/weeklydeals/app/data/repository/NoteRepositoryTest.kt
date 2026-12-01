package ca.weeklydeals.app.data.repository

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.NoteType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NoteRepositoryTest {

    private lateinit var db: DealsDatabase
    private lateinit var repository: NoteRepository
    private var now = 1_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = NoteRepository(db.noteDao) { now }
    }

    @Test fun importingTwiceKeepsPrivateOriginalsAndOnlyAddsMissingRows() = runTest {
        val original = repository.create(title = "Original", body = "Keep")
        val other = original.copy(id = "new-record", shared = true)
        val input = listOf(original.copy(body = "Stale version"), other)
        assertEquals(1, repository.restoreMissing(input))
        assertEquals(0, repository.restoreMissing(input))
        assertEquals(original, repository.get(original.id))
        assertEquals(other.copy(shared = false), repository.get(other.id))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `create stamps createdAt and updatedAt from one clock read`() = runTest {
        val note = repository.create(title = "title", body = "body")

        assertEquals(1_000L, note.createdAt)
        assertEquals(1_000L, note.updatedAt)
        assertEquals(NoteType.NOTE, note.type)
        val stored = db.noteDao.get(note.id)
        assertEquals(note, stored)
    }

    @Test
    fun `edit updates title body and updatedAt but never createdAt`() = runTest {
        val created = repository.create(title = "old title", body = "old body")

        now = 5_000L
        val edited = repository.edit(created.id, "new title", "new body")

        assertNotNull(edited)
        assertEquals("new title", edited!!.title)
        assertEquals("new body", edited.body)
        assertEquals(5_000L, edited.updatedAt)
        assertEquals(1_000L, edited.createdAt)

        val stored = db.noteDao.get(created.id)
        assertNotNull(stored)
        assertEquals("new title", stored!!.title)
        assertEquals("new body", stored.body)
        assertEquals(5_000L, stored.updatedAt)
        assertEquals(1_000L, stored.createdAt)
    }

    @Test
    fun `edit on an unknown id returns null and creates no row`() = runTest {
        now = 5_000L
        val edited = repository.edit("no-such-note", "title", "body")

        assertNull(edited)
        assertNull(db.noteDao.get("no-such-note"))
        assertTrue(db.noteDao.observeAll().first().isEmpty())
    }

    @Test
    fun `edit keeps the shared flag the survivor set`() = runTest {
        val created = repository.create(title = "title", body = "body")
        repository.setShared(created.id, true)

        now = 5_000L
        val edited = repository.edit(created.id, "new title", "new body")

        assertTrue(edited!!.shared)
        assertTrue(db.noteDao.get(created.id)!!.shared)
        assertEquals(1_000L, db.noteDao.get(created.id)!!.createdAt)
    }

    @Test
    fun `create security event stores it with security event type`() = runTest {
        val event = repository.create(
            type = NoteType.SECURITY_EVENT,
            title = "Test incident",
            body = "Security event test",
        )

        assertEquals(NoteType.SECURITY_EVENT, event.type)

        val stored = db.noteDao.get(event.id)

        assertNotNull(stored)
        assertEquals(NoteType.SECURITY_EVENT, stored!!.type)
        assertEquals("Test incident", stored.title)
        assertEquals("Security event test", stored.body)
    }

    @Test
    fun `saveWithPhotos stores image bytes and metadata with a private note`() = runTest {
        val expectedBytes = byteArrayOf(1, 2, 3, 4, 5)
        val input = NotePhotoInput("photo-1", NoteRepository.JPEG_MIME_TYPE, expectedBytes.copyOf())

        val note = repository.saveWithPhotos(null, NoteType.NOTE, "Photo note", "Private details", listOf(input))

        assertEquals("Photo note", note.title)
        assertTrue(input.bytes.all { it == 0.toByte() })
        val metadata = repository.observePhotoMetadata().first()
        assertEquals(1, metadata.size)
        assertEquals(note.id, metadata.single().noteId)
        assertArrayEquals(expectedBytes, repository.getPhoto("photo-1")!!.bytes)
    }

    @Test
    fun `saveWithPhotos also attaches photos to a security event`() = runTest {
        val expectedBytes = byteArrayOf(6, 7, 8)
        val input = NotePhotoInput("photo-event", NoteRepository.JPEG_MIME_TYPE, expectedBytes.copyOf())

        val event = repository.saveWithPhotos(null, NoteType.SECURITY_EVENT, "", "Possible order breach", listOf(input))

        assertEquals(NoteType.SECURITY_EVENT, event.type)
        assertEquals(event.id, repository.observePhotoMetadata().first().single().noteId)
        assertArrayEquals(expectedBytes, repository.getPhoto("photo-event")!!.bytes)
    }

    @Test
    fun `editing keeps the original date and appends a photo`() = runTest {
        val created = repository.create(title = "Old", body = "Old body")
        now = 5_000L
        val edited = repository.saveWithPhotos(
            created.id,
            NoteType.NOTE,
            "Updated",
            "Updated body",
            listOf(NotePhotoInput("photo-2", NoteRepository.JPEG_MIME_TYPE, byteArrayOf(9, 8, 7))),
        )

        assertEquals(created.createdAt, edited.createdAt)
        assertEquals(5_000L, edited.updatedAt)
        assertEquals(created.id, repository.observePhotoMetadata().first().single().noteId)
    }

    @Test
    fun `deleting a note cascades to its attached photos`() = runTest {
        val note = repository.saveWithPhotos(
            null,
            NoteType.NOTE,
            "Photo note",
            "Details",
            listOf(NotePhotoInput("photo-3", NoteRepository.JPEG_MIME_TYPE, byteArrayOf(1, 2, 3))),
        )

        repository.delete(note.id)

        assertTrue(repository.observePhotoMetadata().first().isEmpty())
        assertNull(repository.getPhoto("photo-3"))
    }
}
