package ca.weeklydeals.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.outbox.OutboxDatabase
import ca.weeklydeals.app.data.outbox.OutboxQueue
import ca.weeklydeals.app.data.outbox.OutboxScheduler
import ca.weeklydeals.app.data.outbox.OutboxWorker
import ca.weeklydeals.app.data.outbox.SendResult
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Task 22.3 on a device: an SOS and a chat message queued with no connection wait in the
 * outbox, then go out when the phone reconnects. The first try of the message "loses" the
 * server's reply, so it is retried; the fake server keys every write on the item's client ID,
 * the way `sendDistressAlert` and the Firestore message ID do, so the retry creates no copy.
 * WorkManager's test driver stands in for the network coming back.
 */
@RunWith(AndroidJUnit4::class)
class OutboxReconnectTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, OutboxDatabase::class.java).build()

    /** The fake server: one record per client ID, and how many requests reached it. */
    private val stored = ConcurrentHashMap<String, String>()
    private val requests = ConcurrentHashMap<String, Int>()
    private val lostReplies = ConcurrentHashMap.newKeySet<String>()

    @Before fun setUp() {
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setWorkerFactory(
                OutboxWorker.Factory(
                    dbProvider = { db.outboxDao },
                    sender = { item ->
                        requests.merge(item.clientId, 1, Int::plus)
                        stored.putIfAbsent(item.clientId, item.kind.name)
                        if (lostReplies.remove(item.clientId)) SendResult.Retry else SendResult.Ok
                    },
                    rescheduleAfter = OutboxScheduler(context)::enqueueRetry,
                ),
            )
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @After fun tearDown() {
        WorkManager.getInstance(context).cancelAllWork()
        db.close()
    }

    @Test fun queuedSosAndMessageAreSentOnceWhenThePhoneReconnects() = runBlocking {
        val queue = OutboxQueue({ db.outboxDao }, { "survivor-uid" }, OutboxScheduler(context)::enqueue)
        val sosId = UUID.randomUUID().toString()
        val messageId = UUID.randomUUID().toString()
        lostReplies += messageId

        // Offline: both are saved and a drain waits for the network.
        assertTrue(queue.queue(sosId, LocationReading(53.5461, -113.4938, 12.0, 1_000L)))
        assertTrue(queue.queueMessage(messageId, "conversation-1", "Q2lwaGVydGV4dCBvbmx5"))
        assertEquals(2, db.outboxDao.count())
        assertTrue(requests.isEmpty())

        // Reconnect: the SOS goes out; the message's reply is lost, so it waits 30 s to retry.
        reconnect()
        assertEquals(1, requests[sosId])
        assertEquals(1, requests[messageId])
        assertEquals(1, db.outboxDao.count())
        assertEquals(1, db.outboxDao.get(messageId)!!.attempts)

        // 30 s later the booked retry runs and the message is confirmed.
        db.outboxDao.reschedule(messageId, attempts = 1, nextAttemptAt = 0L)
        reconnect()
        assertEquals(2, requests[messageId])
        assertEquals(0, db.outboxDao.count())

        // Two requests for the message, but one record each on the server: no duplicates.
        assertEquals(mapOf(sosId to "SOS", messageId to "MESSAGE"), stored.toMap())
    }

    /**
     * Meets the network constraint and any initial delay of the waiting drain, then waits until it
     * has finished. A [androidx.work.CoroutineWorker] completes on its own dispatcher, and a retry
     * it books stays BLOCKED until then.
     */
    private fun reconnect() {
        val workManager = WorkManager.getInstance(context)
        val waiting = awaitWork { infos -> infos.singleOrNull { it.state == WorkInfo.State.ENQUEUED } }
        val driver = WorkManagerTestInitHelper.getTestDriver(context)!!
        driver.setInitialDelayMet(waiting.id)
        driver.setAllConstraintsMet(waiting.id)
        awaitWork { infos -> infos.singleOrNull { it.id == waiting.id && it.state.isFinished } }
        assertEquals(WorkInfo.State.SUCCEEDED, workManager.getWorkInfoById(waiting.id).get()!!.state)
    }

    private fun awaitWork(match: (List<WorkInfo>) -> WorkInfo?): WorkInfo {
        val deadline = System.currentTimeMillis() + WAIT_MS
        while (true) {
            val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(OutboxScheduler.WORK_NAME).get()
            match(infos)?.let { return it }
            check(System.currentTimeMillis() < deadline) { "Outbox work never got there: " + infos.map { it.state } }
            Thread.sleep(50)
        }
    }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
