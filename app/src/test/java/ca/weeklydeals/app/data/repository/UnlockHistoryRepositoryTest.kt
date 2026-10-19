package ca.weeklydeals.app.data.repository

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UnlockHistoryRepositoryTest {

    private lateinit var db: DealsDatabase
    private lateinit var repository: UnlockHistoryRepository
    private var now = 10_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = UnlockHistoryRepository(db.unlockAttemptDao) { now }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `an unlock is recorded with the time and success only`() = runTest {
        repository.recordUnlock(failedAt = emptyList())

        val history = repository.observeRecent().first()
        assertEquals(1, history.size)
        assertEquals(10_000L, history.single().at)
        assertEquals(true, history.single().success)
    }

    @Test
    fun `queued wrong codes are recorded as failures before the unlock`() = runTest {
        repository.recordUnlock(failedAt = listOf(4_000L, 7_000L))

        val history = repository.observeRecent().first()
        assertEquals(listOf(10_000L to true, 7_000L to false, 4_000L to false), history.map { it.at to it.success })
    }

    @Test
    fun `every unlock gets its own row`() = runTest {
        repository.recordUnlock(failedAt = emptyList())
        now = 20_000L
        repository.recordUnlock(failedAt = listOf(15_000L))

        val history = repository.observeRecent().first()
        assertEquals(listOf(20_000L, 15_000L, 10_000L), history.map { it.at })
        assertEquals(3, history.map { it.id }.distinct().size)
        assertEquals(1, db.unlockAttemptDao.failureCount(since = 0L))
    }

    @Test
    fun `the history shows the newest 50`() = runTest {
        repository.recordUnlock(failedAt = (1L..60L).toList())

        val history = repository.observeRecent().first()
        assertEquals(50, history.size)
        assertEquals(10_000L, history.first().at)
        assertEquals(12L, history.last().at)
    }
}
