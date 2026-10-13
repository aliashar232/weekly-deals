package ca.weeklydeals.app.data.location

import androidx.room.Room
import app.cash.turbine.test
import ca.weeklydeals.app.data.local.DealsDatabase
import kotlinx.coroutines.delay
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
class FusedLocationRepositoryTest {

    private lateinit var db: DealsDatabase
    private val source = FakeLocationSource()
    private var access = LocationAccess.PRECISE
    private var now = 5_000L
    private lateinit var repository: FusedLocationRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = FusedLocationRepository(
            source = source,
            dao = db.lastLocationDao,
            permissions = { access },
            timeoutMillis = 15_000L,
            clock = { now },
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `refresh saves a successful fix and returns it`() = runTest {
        source.fix = LocationFix(53.5461, -113.4938, 12.0)

        val result = repository.refresh()

        val expected = LocationReading(53.5461, -113.4938, 12.0, recordedAt = 5_000L)
        assertEquals(LocationResult.Success(expected), result)
        assertEquals(expected, repository.lastKnown())
        assertEquals(listOf(true), source.calls)
    }

    @Test
    fun `refresh asks for a balanced fix with approximate permission only`() = runTest {
        access = LocationAccess.APPROXIMATE
        source.fix = LocationFix(53.5, -113.5, 2_000.0)

        repository.refresh()

        assertEquals(listOf(false), source.calls)
    }

    @Test
    fun `refresh without permission never calls the source`() = runTest {
        access = LocationAccess.NONE

        assertEquals(LocationResult.PermissionMissing, repository.refresh())
        assertEquals(emptyList<Boolean>(), source.calls)
        assertNull(repository.lastKnown())
    }

    @Test
    fun `no fix leaves the cached location unchanged`() = runTest {
        source.fix = LocationFix(1.0, 2.0, 3.0)
        repository.refresh()
        val cached = repository.lastKnown()

        now = 9_000L
        source.fix = null
        assertEquals(LocationResult.Unavailable, repository.refresh())
        assertEquals(cached, repository.lastKnown())
    }

    @Test
    fun `provider exception is Unavailable and keeps the cache`() = runTest {
        source.fix = LocationFix(1.0, 2.0, 3.0)
        repository.refresh()
        val cached = repository.lastKnown()

        source.error = IllegalStateException("location services off")
        assertEquals(LocationResult.Unavailable, repository.refresh())
        assertEquals(cached, repository.lastKnown())
    }

    @Test
    fun `revoked permission during the request is PermissionMissing`() = runTest {
        source.error = SecurityException("revoked")

        assertEquals(LocationResult.PermissionMissing, repository.refresh())
    }

    @Test
    fun `timeout is Unavailable`() = runTest {
        source.fix = LocationFix(1.0, 2.0, 3.0)
        source.delayMillis = 20_000L

        assertEquals(LocationResult.Unavailable, repository.refresh())
        assertNull(repository.lastKnown())
    }

    @Test
    fun `observeLastKnown emits null then the saved reading`() = runTest {
        repository.observeLastKnown().test {
            assertNull(awaitItem())
            source.fix = LocationFix(53.5, -113.5, 5.0)
            repository.refresh()
            assertEquals(LocationReading(53.5, -113.5, 5.0, 5_000L), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    private class FakeLocationSource : LocationSource {
        var fix: LocationFix? = null
        var error: Exception? = null
        var delayMillis = 0L
        val calls = mutableListOf<Boolean>()

        override suspend fun currentFix(precise: Boolean): LocationFix? {
            calls += precise
            if (delayMillis > 0) delay(delayMillis)
            error?.let { throw it }
            return fix
        }
    }
}
