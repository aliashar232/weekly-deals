package ca.weeklydeals.app.data.export

import androidx.room.Room
import ca.weeklydeals.app.data.local.ChainVerification
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.NoteHashChain
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.NoteRepository
import java.io.ByteArrayOutputStream
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TimelineVerificationExportTest {

    private lateinit var db: DealsDatabase
    private lateinit var repository: NoteRepository
    private var now = 1_764_200_000_000L // 2025-11-27T...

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
    fun `timeline verification summary reports intact chain and avoids prohibited claims`() = runTest {
        val first = repository.create(NoteType.NOTE, "First note", "Saved detail A")
        now += 3_600_000L
        val second = repository.create(NoteType.SECURITY_EVENT, "Incident", "Saved detail B")
        val exportedAt = now + 60_000L

        val snapshot = repository.exportSnapshot(
            start = first.createdAt - 1_000L,
            end = second.createdAt + 1_000L,
            types = setOf(NoteType.NOTE, NoteType.SECURITY_EVENT),
        )
        val verification = repository.verifyChain()
        val summary = TimelineVerificationSummary.from(snapshot, verification, exportedAt, "2.1.0")

        assertEquals(2, summary.entryCount)
        assertEquals(first.createdAtIso, summary.firstEntryIso)
        assertEquals(second.createdAtIso, summary.lastEntryIso)
        assertEquals(second.chainHash, summary.finalChainHash)
        assertEquals(NoteHashChain.formatIso(exportedAt), summary.exportedAtIso)
        assertEquals("2.1.0", summary.appVersion)
        assertEquals("Record intact - 2 entries verified", summary.verificationResultText())

        val joined = summary.summaryLines().joinToString("\n")
        assertTrue(joined.contains("These entries were written on this phone."))
        assertTrue(joined.contains("To give this timeline an outside date, share it with a trusted advocate or legal clinic soon after writing."))
        assertFalse(joined.lowercase().contains("court-ready"))
        assertFalse(joined.lowercase().contains("proof"))
        assertFalse(joined.contains("184(2)"))
    }

    @Test
    fun `timeline verification summary reports tampered entry index`() = runTest {
        val first = repository.create(NoteType.NOTE, "First", "Original")
        now += 60_000L
        val second = repository.create(NoteType.SECURITY_EVENT, "Second", "Original 2")

        db.openHelper.writableDatabase.execSQL(
            "UPDATE notes SET body = 'Altered' WHERE id = ?",
            arrayOf(second.id),
        )

        val snapshot = repository.exportSnapshot(
            start = first.createdAt - 1_000L,
            end = second.createdAt + 1_000L,
            types = setOf(NoteType.NOTE, NoteType.SECURITY_EVENT),
        )
        val verification = repository.verifyChain()
        assertTrue(verification is ChainVerification.Broken)
        val summary = TimelineVerificationSummary.from(snapshot, verification, now + 10_000L, "1.0")
        assertEquals("Changed after saving: entry 2", summary.verificationResultText())
    }

    @Test
    fun `generic exported file name uses receipt date pattern`() {
        val name = EvidenceExports.genericFileName(1_764_201_600_000L) // 2025-11-27T00:00:00Z
        assertEquals("receipt-2025-11-27.pdf", name)
        assertFalse(name.lowercase().contains("evidence"))
    }

    @Test
    fun `per-entry metadata includes ISO timestamp, 12-char short hash, and edit timestamp when edited`() = runTest {
        val first = repository.create(NoteType.NOTE, "Entry 1", "Body 1")
        val initialLines = entryMetadataLines(first)
        assertTrue(initialLines.any { it == "Recorded (ISO UTC): ${first.createdAtIso}" })
        assertTrue(initialLines.any { it == "Entry hash (short): ${first.chainHash.take(12)}" })
        assertEquals(12, NoteHashChain.shortHash(first.chainHash).length)
        assertFalse(initialLines.any { it.startsWith("Edited") })

        now += 30_000L
        val edited = repository.edit(first.id, "Entry 1", "Body 2")!!
        val editedLines = entryMetadataLines(edited)
        assertTrue(editedLines.any { it == "Edited (ISO UTC): ${edited.editedAtIso}" })
        assertTrue(editedLines.any { it == "Entry hash (short): ${edited.chainHash.take(12)}" })
    }
}
