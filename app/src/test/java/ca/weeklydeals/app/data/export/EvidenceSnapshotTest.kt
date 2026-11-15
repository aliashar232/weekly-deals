package ca.weeklydeals.app.data.export

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.NotePhotoEntity
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.NoteRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EvidenceSnapshotTest {
    private lateinit var db: DealsDatabase
    private var now = 1000L
    private lateinit var notes: NoteRepository
    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java).allowMainThreadQueries().build()
        notes = NoteRepository(db.noteDao) { now }
    }
    @After fun tearDown() { db.close() }

    @Test fun `snapshot filters original creation time and types with deterministic ordering`() = runTest {
        val first = notes.create(title = "First", body = "Text")
        now = 1999L
        val last = notes.create(title = "Last", body = "Text")
        now = 2000L
        notes.create(title = "Excluded midnight", body = "Text")
        now = 999L
        val before = notes.create(title = "Excluded before", body = "Text")
        now = 1500L
        val event = notes.create(NoteType.SECURITY_EVENT, "Event", "Text")
        now = 9000L
        notes.edit(first.id, "Edited", "Changed text")
        notes.edit(before.id, "Still excluded", "Changed text")
        val snapshot = notes.exportSnapshot(1000L, 2000L, setOf(NoteType.NOTE))
        assertEquals(listOf(first.id, last.id), snapshot.entries.map { it.id })
        assertEquals(1000L, snapshot.entries.first().createdAt)
        assertEquals(9000L, snapshot.entries.first().updatedAt)
        assertEquals("Changed text", snapshot.entries.first().body)
        assertEquals(listOf(event.id), notes.exportSnapshot(1000L, 2000L, setOf(NoteType.SECURITY_EVENT)).entries.map { it.id })
    }

    @Test fun `snapshot includes only selected attachments and does not change records`() = runTest {
        val selected = notes.create(title = "Selected", body = "Text")
        db.noteDao.insertPhotos(listOf(NotePhotoEntity("photo", selected.id, "image/jpeg", byteArrayOf(4, 5), 1001L)))
        now = 3000L
        val outside = notes.create(title = "Outside", body = "Text")
        db.noteDao.insertPhotos(listOf(NotePhotoEntity("outside-photo", outside.id, "image/jpeg", byteArrayOf(6), 3001L)))
        val snapshot = notes.exportSnapshot(1000L, 2000L, setOf(NoteType.NOTE))
        assertEquals(listOf("photo"), snapshot.photos.map { it.id })
        assertEquals(1001L, snapshot.photos.single().createdAt)
        assertEquals(selected, notes.get(selected.id))
        assertArrayEquals(byteArrayOf(4, 5), notes.getPhoto("photo")!!.bytes)
        assertTrue(notes.exportSnapshot(4000L, 5000L, setOf(NoteType.NOTE)).entries.isEmpty())
    }
}
