package ca.weeklydeals.app.data.local

import androidx.room.Room
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.NoteRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NoteHashChainTest {

    private lateinit var db: DealsDatabase
    private lateinit var repository: NoteRepository
    private var now = 1_700_000_000_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = NoteRepository(db.noteDao) { now }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `empty chain verifies as intact with zero entries`() = runTest {
        val result = repository.verifyChain()
        assertEquals(ChainVerification.Intact(0, NoteHashChain.GENESIS_HASH), result)
    }

    @Test
    fun `created notes link together from genesis and verify intact`() = runTest {
        val first = repository.create(NoteType.NOTE, "First", "Alpha")
        now += 60_000L
        val second = repository.create(NoteType.SECURITY_EVENT, "Incident", "Beta")
        now += 60_000L
        val third = repository.create(NoteType.NOTE, "Third", "Gamma")

        assertEquals(NoteHashChain.GENESIS_HASH, first.previousChainHash)
        assertEquals(first.originalHash, second.previousChainHash)
        assertEquals(second.originalHash, third.previousChainHash)
        assertEquals(NoteHashChain.formatIso(first.createdAt), first.createdAtIso)
        assertEquals(64, first.chainHash.length)

        val result = repository.verifyChain()
        assertEquals(ChainVerification.Intact(3, third.chainHash), result)
    }

    @Test
    fun `editing a note records edit timestamp and preserves chain links`() = runTest {
        val first = repository.create(NoteType.NOTE, "First", "Original body")
        now += 60_000L
        val second = repository.create(NoteType.SECURITY_EVENT, "Second", "Follow-up")
        now += 120_000L
        val edited = repository.edit(first.id, "First", "Revised body")!!

        assertEquals(first.originalHash, edited.originalHash)
        assertNotEquals(first.chainHash, edited.chainHash)
        assertEquals(NoteHashChain.formatIso(now), edited.editedAtIso)
        assertEquals(edited.originalHash, second.previousChainHash)

        val result = repository.verifyChain()
        assertTrue(result is ChainVerification.Intact)
        assertEquals(2, (result as ChainVerification.Intact).verifiedCount)
    }

    @Test
    fun `tampering with a saved note body is detected at the tampered entry`() = runTest {
        val first = repository.create(NoteType.NOTE, "First", "Original")
        now += 60_000L
        val second = repository.create(NoteType.SECURITY_EVENT, "Second", "Untouched")
        now += 60_000L
        repository.create(NoteType.NOTE, "Third", "Later")

        db.openHelper.writableDatabase.execSQL(
            "UPDATE notes SET body = 'Tampered text' WHERE id = ?",
            arrayOf(second.id),
        )

        val result = repository.verifyChain()
        assertTrue(result is ChainVerification.Broken)
        val broken = result as ChainVerification.Broken
        assertEquals(2, broken.firstBrokenIndex)
        assertEquals(second.id, broken.entryId)
        assertEquals(3, broken.totalCount)
        assertNotEquals(first.id, broken.entryId)
    }

    @Test
    fun `tampering with an edited note after editing is detected`() = runTest {
        val first = repository.create(NoteType.NOTE, "Title", "V1")
        now += 30_000L
        repository.edit(first.id, "Title", "V2")

        db.openHelper.writableDatabase.execSQL(
            "UPDATE notes SET body = 'V2-tampered' WHERE id = ?",
            arrayOf(first.id),
        )

        val result = repository.verifyChain()
        assertTrue(result is ChainVerification.Broken)
        assertEquals(1, (result as ChainVerification.Broken).firstBrokenIndex)
    }

    @Test
    fun `deleting a middle entry breaks the chain at the following entry`() = runTest {
        repository.create(NoteType.NOTE, "First", "A")
        now += 60_000L
        val second = repository.create(NoteType.NOTE, "Second", "B")
        now += 60_000L
        val third = repository.create(NoteType.NOTE, "Third", "C")

        repository.delete(second.id)

        val result = repository.verifyChain()
        assertTrue(result is ChainVerification.Broken)
        val broken = result as ChainVerification.Broken
        assertEquals(2, broken.firstBrokenIndex)
        assertEquals(third.id, broken.entryId)
    }
}
