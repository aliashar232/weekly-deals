package ca.weeklydeals.app.data.outbox

import androidx.room.Room
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import ca.weeklydeals.app.data.outbox.dao.OutboxDao
import ca.weeklydeals.app.data.outbox.entity.OutboxItem
import ca.weeklydeals.app.data.outbox.entity.OutboxKind
import ca.weeklydeals.app.data.outbox.entity.OutboxStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class OutboxWorkerTest {

    private val context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, OutboxDatabase::class.java).allowMainThreadQueries().build()
    private val dao = db.outboxDao
    private val sent = mutableListOf<String>()
    private val results = mutableMapOf<String, SendResult>()
    private val reschedules = mutableListOf<Long>()

    @After
    fun tearDown() {
        db.close()
    }

    private fun worker(dbProvider: () -> OutboxDao = { dao }): OutboxWorker =
        TestListenableWorkerBuilder<OutboxWorker>(context)
            .setWorkerFactory(
                OutboxWorker.Factory(
                    dbProvider = dbProvider,
                    sender = { item ->
                        sent += item.clientId
                        results[item.clientId] ?: SendResult.Ok
                    },
                    rescheduleAfter = { reschedules += it },
                ),
            )
            .build()

    private suspend fun put(id: String, kind: OutboxKind, dueAt: Long = 0L) {
        dao.upsert(OutboxItem(id, kind, "{}", nextAttemptAt = dueAt))
    }

    @Test
    fun `an SOS goes before older messages, and delivered items leave the outbox`() = runBlocking {
        put("message-1", OutboxKind.MESSAGE, dueAt = 1L)
        put("sos-1", OutboxKind.SOS, dueAt = 2L)

        assertEquals(ListenableWorker.Result.success(), worker().doWork())

        assertEquals(listOf("sos-1", "message-1"), sent)
        assertEquals(0, dao.count())
        assertTrue(reschedules.isEmpty())
    }

    @Test
    fun `a failed send waits 30 s and books the next run for then`() = runBlocking {
        put("sos-1", OutboxKind.SOS)
        results["sos-1"] = SendResult.Retry
        val before = System.currentTimeMillis()

        assertEquals(ListenableWorker.Result.success(), worker().doWork())

        val item = dao.get("sos-1")!!
        assertEquals(1, item.attempts)
        assertTrue(item.nextAttemptAt - before in OutboxWorker.BASE_BACKOFF_MS..OutboxWorker.BASE_BACKOFF_MS + 5_000L)
        assertTrue(reschedules.single() in OutboxWorker.BASE_BACKOFF_MS - 5_000L..OutboxWorker.BASE_BACKOFF_MS)
        // Each item is tried once per run; the retry waits for its turn.
        assertEquals(listOf("sos-1"), sent)
    }

    @Test
    fun `a refused item is kept as FAILED and not retried`() = runBlocking {
        put("message-1", OutboxKind.MESSAGE)
        results["message-1"] = SendResult.Rejected

        worker().doWork()

        assertEquals(OutboxStatus.FAILED, dao.get("message-1")!!.status)
        assertTrue(reschedules.isEmpty())
    }

    @Test
    fun `an item not due yet is not sent, and the next run is booked for its time`() = runBlocking {
        put("message-1", OutboxKind.MESSAGE, dueAt = System.currentTimeMillis() + 60_000L)

        worker().doWork()

        assertTrue(sent.isEmpty())
        assertTrue(reschedules.single() in 55_000L..60_000L)
    }

    @Test
    fun `a sender crash counts as a retry, never a loss`() = runBlocking {
        put("sos-1", OutboxKind.SOS)
        val crashing = TestListenableWorkerBuilder<OutboxWorker>(context)
            .setWorkerFactory(OutboxWorker.Factory({ dao }, { error("boom") }, { reschedules += it }))
            .build()

        assertEquals(ListenableWorker.Result.success(), crashing.doWork())

        assertEquals(1, dao.get("sos-1")!!.attempts)
    }

    @Test
    fun `an unreadable outbox falls back to WorkManager's retry`() = runBlocking {
        assertEquals(ListenableWorker.Result.retry(), worker(dbProvider = { error("no key") }).doWork())
        assertNull(dao.get("sos-1"))
    }

    @Test
    fun `backoff doubles from 30 s and stops at one hour`() {
        assertEquals(30_000L, OutboxWorker.backoffMillis(1))
        assertEquals(60_000L, OutboxWorker.backoffMillis(2))
        assertEquals(120_000L, OutboxWorker.backoffMillis(3))
        assertEquals(3_600_000L, OutboxWorker.backoffMillis(9))
        assertEquals(3_600_000L, OutboxWorker.backoffMillis(Int.MAX_VALUE))
    }
}
