package ca.weeklydeals.app.data.local

import androidx.room.Room
import app.cash.turbine.test
import ca.weeklydeals.app.data.local.entity.LastLocationEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LastLocationDaoTest {

    private lateinit var db: DealsDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(latitude: Double, recordedAt: Long) =
        LastLocationEntity(latitude = latitude, longitude = -113.49, accuracyMeters = 10.0, recordedAt = recordedAt)

    @Test
    fun `get returns null before anything is saved`() = runTest {
        assertNull(db.lastLocationDao.get())
    }

    @Test
    fun `upsert keeps a single row and overwrites it`() = runTest {
        db.lastLocationDao.upsert(entity(53.0, 1_000L))
        db.lastLocationDao.upsert(entity(54.0, 2_000L))

        assertEquals(entity(54.0, 2_000L), db.lastLocationDao.get())
        val count = db.query("SELECT COUNT(*) FROM last_location", null).use { it.moveToFirst(); it.getInt(0) }
        assertEquals(1, count)
    }

    @Test
    fun `observe emits null then each saved row`() = runTest {
        db.lastLocationDao.observe().test {
            assertNull(awaitItem())
            db.lastLocationDao.upsert(entity(53.0, 1_000L))
            assertEquals(entity(53.0, 1_000L), awaitItem())
            db.lastLocationDao.clear()
            assertNull(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }
}
