package ca.weeklydeals.app.data.repository

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.NoteType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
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
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            DealsDatabase::class.java
        )
            .allowMainThreadQueries()
            .build()

        repository = NoteRepository(db.noteDao) { now }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `create stamps createdAt and updatedAt from one clock read`() = runTest {
        val note = repository.create(
            title = "title",
            body = "body"
        )

        assertEquals(1_000L, note.createdAt)
        assertEquals(1_000L, note.updatedAt)
        assertEquals(NoteType.NOTE, note.type)

        val stored = db.noteDao.get(note.id)
        assertEquals(note, stored)
    }

    @Test
    fun `edit updates title body and updatedAt but never createdAt`() = runTest {
        val created = repository.create(
            title = "old title",
            body = "old body"
        )

        now = 5_000L

        val edited = repository.edit(
            created.id,
            "new title",
            "new body"
        )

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

        val edited = repository.edit(
            "no-such-note",
            "title",
            "body"
        )

        assertNull(edited)
        assertNull(db.noteDao.get("no-such-note"))
        assertTrue(db.noteDao.observeAll().first().isEmpty())
    }

    @Test
    fun `edit keeps the shared flag the survivor set`() = runTest {
        val created = repository.create(
            title = "title",
            body = "body"
        )

        repository.setShared(created.id, true)

        now = 5_000L

        val edited = repository.edit(
            created.id,
            "new title",
            "new body"
        )

        assertTrue(edited!!.shared)
        assertTrue(db.noteDao.get(created.id)!!.shared)
        assertEquals(
            1_000L,
            db.noteDao.get(created.id)!!.createdAt
        )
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
}