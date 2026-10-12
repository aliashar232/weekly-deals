package ca.weeklydeals.app.location

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.location.FusedLocationRepository
import ca.weeklydeals.app.data.location.LocationAccess
import ca.weeklydeals.app.data.location.LocationFix
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.location.LocationResult
import ca.weeklydeals.app.data.location.LocationSource
import java.io.File
import java.security.SecureRandom
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The last known location (backlog 3.3) is stored in the SQLCipher database: it survives a
 * close/reopen with the same key, and its coordinates are not readable in the file on disk.
 * Needs a device or emulator (`./gradlew connectedDebugAndroidTest`).
 */
@RunWith(AndroidJUnit4::class)
class LastLocationSqlCipherTest {

    private lateinit var context: Context
    private lateinit var key: ByteArray

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        deleteDatabaseFiles()
        key = ByteArray(32).also { SecureRandom().nextBytes(it) }
    }

    @After
    fun tearDown() {
        if (::key.isInitialized) key.fill(0)
        deleteDatabaseFiles()
    }

    @Test
    fun lastLocationIsPersistedEncrypted() {
        val fix = LocationFix(latitude = 12.3456789, longitude = 98.7654321, accuracyMeters = 7.0)
        val source = object : LocationSource {
            override suspend fun currentFix(precise: Boolean): LocationFix = fix
        }

        val db = DealsDatabase.open(context, key)
        val result = runBlocking {
            FusedLocationRepository(source, db.lastLocationDao, { LocationAccess.PRECISE }, clock = { 42L }).refresh()
        }
        db.close()
        val expected = LocationReading(fix.latitude, fix.longitude, fix.accuracyMeters, 42L)
        assertEquals(LocationResult.Success(expected), result)

        val reopened = DealsDatabase.open(context, key)
        try {
            val stored = runBlocking {
                FusedLocationRepository(source, reopened.lastLocationDao, { LocationAccess.NONE }).lastKnown()
            }
            assertEquals(expected, stored)
        } finally {
            reopened.close()
        }

        val files = databaseFiles().filter(File::exists)
        assertTrue("database file was not created", files.isNotEmpty())
        for (file in files) {
            val text = String(file.readBytes(), Charsets.ISO_8859_1)
            assertFalse("${file.name} is plain SQLite", text.contains("SQLite format 3"))
            assertFalse("${file.name} contains last_location in plaintext", text.contains("last_location"))
        }
    }

    private fun databaseFiles(): List<File> {
        val main = context.getDatabasePath(DealsDatabase.FILE_NAME)
        return listOf(main) + listOf("-wal", "-shm", "-journal").map { File(main.path + it) }
    }

    private fun deleteDatabaseFiles() {
        context.deleteDatabase(DealsDatabase.FILE_NAME)
        databaseFiles().forEach(File::delete)
    }
}
