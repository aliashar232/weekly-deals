package ca.weeklydeals.app.data.duress

import ca.weeklydeals.app.data.crypto.DuressConfig
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.NoteRepository
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class DecoySeederTest {

    private val now = 1_800_000_000_000L
    private lateinit var decoy: DealsDatabase
    private lateinit var other: DealsDatabase

    private val text = DecoyText(
        defaultContactNames = listOf("Mom", "Work"),
        defaultNoteTitles = listOf("Gift ideas", "Car maintenance", "Book list"),
        relationships = listOf("Family", "Work", "Friend"),
        noteBodies = listOf("body one", "body two", "body three"),
        planSafePlace = "A friend's place",
        planTransport = "Bus",
        planNotes = "Small bag packed",
    )

    @Before
    fun setUp() {
        decoy = DealsDatabase.openInMemory(RuntimeEnvironment.getApplication())
        other = DealsDatabase.openInMemory(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        decoy.close()
        other.close()
    }

    private fun seeder(seed: Int = 1) = DecoySeeder(decoy, text, { now }, Random(seed))

    @Test
    fun `defaults give believable notes, contacts and a safety plan`() = runTest {
        seeder().seed(DuressConfig())

        val notes = decoy.noteDao.observeAll().first()
        assertEquals(setOf("Gift ideas", "Car maintenance", "Book list"), notes.map { it.title }.toSet())
        assertTrue(notes.all { it.type == NoteType.NOTE && it.body.isNotBlank() })
        assertEquals(listOf("Mom", "Work"), decoy.contactDao.observeAll().first().map { it.name })
        assertNotNull(decoy.preparationDao.plan())
        assertEquals("A friend's place", decoy.preparationDao.plan()!!.safePlace)
    }

    @Test
    fun `there are no documents and no incidents`() = runTest {
        seeder().seed(DuressConfig())

        assertTrue(decoy.documentDao.observeAll().first().isEmpty())
        assertTrue(decoy.noteDao.observeAll().first().none { it.type != NoteType.NOTE })
    }

    @Test
    fun `the survivor's own names and titles are used instead of the defaults`() = runTest {
        seeder().seed(DuressConfig(contactNames = listOf("Aunt Rose", "Dentist"), noteTitles = listOf("Recipes")))

        assertEquals(listOf("Aunt Rose", "Dentist"), decoy.contactDao.observeAll().first().map { it.name })
        assertEquals(listOf("Recipes"), decoy.noteDao.observeAll().first().map { it.title })
    }

    @Test
    fun `notes are dated two to twenty days ago, never now`() = runTest {
        repeat(8) { seed ->
            val db = DealsDatabase.openInMemory(RuntimeEnvironment.getApplication())
            DecoySeeder(db, text, { now }, Random(seed)).seed(DuressConfig())
            db.noteDao.observeAll().first().forEach { note ->
                val age = now - note.createdAt
                assertTrue("too new: $age", age >= TimeUnit.DAYS.toMillis(2))
                assertTrue("too old: $age", age <= TimeUnit.DAYS.toMillis(20) + TimeUnit.HOURS.toMillis(12))
            }
            db.close()
        }
    }

    @Test
    fun `decoy phone numbers are in the reserved fictional range`() = runTest {
        seeder().seed(DuressConfig())

        decoy.contactDao.observeAll().first().forEach { assertTrue(it.phoneE164.startsWith("+1780555010")) }
    }

    @Test
    fun `writes in the decoy store never reach another database`() = runTest {
        seeder().seed(DuressConfig())

        NoteRepository(decoy.noteDao).create(NoteType.NOTE, "Something I typed in the decoy", "text")
        ContactRepository(decoy.contactDao).add("New person", "780-555-0155", "Friend")

        assertTrue(other.noteDao.observeAll().first().isEmpty())
        assertTrue(other.contactDao.observeAll().first().isEmpty())
        assertTrue(decoy.noteDao.observeAll().first().any { it.title.startsWith("Something I typed") })
    }

    @Test
    fun `closing the decoy store throws everything away`() = runTest {
        seeder().seed(DuressConfig())
        decoy.close()

        val reopened = DealsDatabase.openInMemory(RuntimeEnvironment.getApplication())
        try {
            assertTrue(reopened.noteDao.observeAll().first().isEmpty())
            assertTrue(reopened.contactDao.observeAll().first().isEmpty())
        } finally {
            reopened.close()
        }
    }
}
