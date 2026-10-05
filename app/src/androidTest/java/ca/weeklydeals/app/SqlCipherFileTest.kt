package ca.weeklydeals.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.NoteEntity
import java.io.File
import java.security.SecureRandom
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Proves the survivor's local store is really encrypted on disk (design doc 3.3.3.c / 3.3.4).
 *
 * This is an instrumented test and needs a connected device or emulator
 * (`./gradlew.bat connectedDebugAndroidTest`): [DealsDatabase.open] loads the native SQLCipher
 * library with `System.loadLibrary("sqlcipher")`, which a JVM Robolectric unit test cannot do.
 */
@RunWith(AndroidJUnit4::class)
class SqlCipherFileTest {

    private lateinit var context: Context
    private lateinit var key: ByteArray
    private lateinit var db: DealsDatabase

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        deleteDatabaseFiles()
        key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        db = DealsDatabase.open(context, key)
    }

    @After
    fun tearDown() {
        if (::db.isInitialized && db.isOpen) db.close()
        if (::key.isInitialized) key.fill(0)
        deleteDatabaseFiles()
    }

    @Test
    fun databaseFileContainsNeitherPlaintextNorTheSqliteHeader() {
        runBlocking {
            db.noteDao.insert(
                NoteEntity(id = "probe", body = PLAINTEXT_MARKER, createdAt = 0, updatedAt = 0),
            )
            // Guard against a vacuous pass: the marker must really be in the database before we
            // look for it in the file.
            val stored = db.noteDao.get("probe")
            assertNotNull("probe row was not written", stored)
            assertEquals(PLAINTEXT_MARKER, stored!!.body)
        }

        // Closing the last connection checkpoints the WAL into the main file, so the row's page
        // is now in deals.db itself.
        db.close()

        val mainFile = context.getDatabasePath(DealsDatabase.FILE_NAME)
        assertTrue("database file was not created", mainFile.exists())
        val raw = mainFile.readBytes()
        // One page of SQLCipher output at the very least; an empty or truncated file would make
        // the absence checks below meaningless.
        assertTrue("database file is only ${raw.size} bytes", raw.size >= MIN_FILE_BYTES)

        // A plain SQLite file always starts with this header. SQLCipher encrypts page 1 too, so
        // its presence anywhere means the open helper silently fell back to unencrypted SQLite.
        assertFalse(
            "deals.db is a plain SQLite file",
            raw.containsBytes(SQLITE_HEADER.toByteArray(Charsets.US_ASCII)),
        )

        // Search for the marker's exact ASCII bytes rather than decoding the file into a String:
        // no charset decoding means no byte sequence can be mangled or merged into something
        // that hides (or fakes) a match. Sidecar files are scanned too in case anything was left
        // behind in a WAL or rollback journal.
        val marker = PLAINTEXT_MARKER.toByteArray(Charsets.US_ASCII)
        for (file in databaseFiles().filter(File::exists)) {
            assertFalse(
                "plaintext marker found in ${file.name}",
                file.readBytes().containsBytes(marker),
            )
        }
    }

    private fun databaseFiles(): List<File> {
        val main = context.getDatabasePath(DealsDatabase.FILE_NAME)
        return listOf(main) + SIDECAR_SUFFIXES.map { File(main.path + it) }
    }

    private fun deleteDatabaseFiles() {
        context.deleteDatabase(DealsDatabase.FILE_NAME)
        databaseFiles().forEach(File::delete)
    }

    private fun ByteArray.containsBytes(needle: ByteArray): Boolean {
        if (needle.isEmpty()) return true
        outer@ for (start in 0..size - needle.size) {
            for (i in needle.indices) {
                if (this[start + i] != needle[i]) continue@outer
            }
            return true
        }
        return false
    }

    private companion object {
        const val PLAINTEXT_MARKER = "PLAINTEXT_MARKER_c4f19a2b"
        const val SQLITE_HEADER = "SQLite format 3"
        const val MIN_FILE_BYTES = 4096
        val SIDECAR_SUFFIXES = listOf("-wal", "-shm", "-journal")
    }
}
