package ca.weeklydeals.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.crypto.GateResult
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.DocCategory
import ca.weeklydeals.app.data.repository.DocumentRepository
import ca.weeklydeals.app.data.repository.NoteRepository
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Demo test 5.4 on a real device, with the real AndroidKeyStore, PBKDF2 and SQLCipher: a note
 * and a document saved behind the Privacy PIN leave no readable trace in any stored file once
 * the app is locked, a wrong PIN or a guessed key cannot open them, and the right PIN brings
 * them back intact (design doc 3.3.3.e, 3.3.4, acceptance test 4.3).
 *
 * The store lives in its own temp files, laid out like `AppContainer` (gate files, `deals.db`,
 * `docs/`), so the test never touches the app's real data on the device.
 */
@RunWith(AndroidJUnit4::class)
class EncryptedAtRestTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.cacheDir, "at-rest-" + UUID.randomUUID()).apply { mkdirs() }
    private val docsDir = File(dir, "docs")
    private val dbName = "at-rest-${UUID.randomUUID()}.db"
    private val keyManager = KeyManager(context, gateFile = File(dir, KeyManager.GATE_FILE_NAME))

    @After fun cleanUp() {
        context.deleteDatabase(dbName)
        dir.deleteRecursively()
    }

    @Test fun savedNotesAndDocumentsAreUnreadableWithoutThePasscode() = runBlocking {
        keyManager.setUp(PIN)
        val gate = PasscodeGate(keyManager, wait = {})
        var noteId = ""
        var documentId = ""

        withStore(gate, "#$PIN") { db ->
            noteId = NoteRepository(db.noteDao).create(title = "Incident", body = NOTE_TEXT).id
            val bytes = DOCUMENT_TEXT.toByteArray(Charsets.US_ASCII)
            documentId = DocumentRepository(db.documentDao, db.documentKeysetDao, docsDir)
                .add("statement.txt", "text/plain", bytes, DocCategory.LEGAL).id
        }

        // Locked, as after Exit: every byte the store left on the phone.
        val stored = storedFiles()
        assertTrue("no database file", stored.any { it.name == dbName })
        assertTrue("no encrypted document", stored.any { it.parentFile == docsDir })
        assertTrue("no gate file", stored.any { it.name == KeyManager.GATE_FILE_NAME })
        for (file in stored) {
            val raw = file.readBytes()
            assertFalse("note text readable in ${file.name}", raw.contains(NOTE_TEXT))
            assertFalse("document text readable in ${file.name}", raw.contains(DOCUMENT_TEXT))
            assertFalse("PIN readable in ${file.name}", raw.contains(PIN))
            assertFalse("${file.name} is a plain SQLite file", raw.contains(SQLITE_HEADER))
        }

        // Without the passcode: a wrong PIN is refused, and a guessed key cannot open the file.
        assertEquals(GateResult.Rejected, gate.submit("#$WRONG_PIN"))
        val guess = ByteArray(KeyManager.KEY_BYTES).also(SecureRandom()::nextBytes)
        try {
            DealsDatabase.open(context, guess, dbName).close()
            fail("deals.db opened without the passcode")
        } catch (expected: Exception) {
            // SQLCipher: "file is not a database".
        }

        // With it, everything comes back, so the checks above did not pass on an empty store.
        withStore(gate, "#$PIN") { db ->
            assertEquals(NOTE_TEXT, db.noteDao.get(noteId)?.body)
            val read = DocumentRepository(db.documentDao, db.documentKeysetDao, docsDir).read(documentId)
            assertArrayEquals(DOCUMENT_TEXT.toByteArray(Charsets.US_ASCII), read)
        }
    }

    /** Unlocks with [code] and opens the store like `AppContainer.unlock`, then locks again. */
    private suspend fun withStore(gate: PasscodeGate, code: String, block: suspend (DealsDatabase) -> Unit) {
        val unlocked = gate.submit(code)
        assertTrue("$code did not unlock", unlocked is GateResult.Unlocked)
        val key = (unlocked as GateResult.Unlocked).key
        val db = DealsDatabase.open(context, key, dbName)
        try {
            block(db)
        } finally {
            // Closing checkpoints the WAL into deals.db, as Exit does.
            db.close()
            key.fill(0)
        }
    }

    private fun storedFiles(): List<File> {
        val main = context.getDatabasePath(dbName)
        val database = listOf(main) + listOf("-wal", "-shm", "-journal").map { File(main.path + it) }
        return (dir.walkTopDown().filter(File::isFile) + database.filter(File::exists)).toList()
    }

    private fun ByteArray.contains(text: String): Boolean {
        val needle = text.toByteArray(Charsets.US_ASCII)
        return (0..size - needle.size).any { start -> needle.indices.all { this[start + it] == needle[it] } }
    }

    private companion object {
        const val PIN = "482913"
        const val WRONG_PIN = "000000"
        const val NOTE_TEXT = "He took my phone at 9 pm - PLAINTEXT_NOTE_7d3e"
        const val DOCUMENT_TEXT = "Fictional court order for Jane Example - PLAINTEXT_DOC_91ab"
        const val SQLITE_HEADER = "SQLite format 3"
    }
}
