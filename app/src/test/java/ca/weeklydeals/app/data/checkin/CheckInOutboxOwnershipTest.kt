package ca.weeklydeals.app.data.checkin

import androidx.room.Room
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.outbox.OutboxDatabase
import ca.weeklydeals.app.data.outbox.OutboxQueue
import ca.weeklydeals.app.data.outbox.SosPayload
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CheckInOutboxOwnershipTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), OutboxDatabase::class.java).allowMainThreadQueries().build()
    private var uid: String? = "owner"
    private var scheduled = 0
    private val fix = LocationReading(53.5, -113.5, 20.0, 1234)
    @After fun close() { db.close() }
    @Test fun `check in queues in the existing SOS format for its original account`() = runBlocking {
        val queue = OutboxQueue({ db.outboxDao }, { uid }, { scheduled++ })
        assertTrue(queue.queueForOwner("timer", fix, "owner"))
        assertEquals(SosPayload("owner", fix), SosPayload.fromJson(db.outboxDao.get("timer")!!.payloadJson))
        assertEquals(1, scheduled)
    }
    @Test fun `another signed in account cannot send the old owners timer`() = runBlocking {
        uid = "other"
        val queue = OutboxQueue({ db.outboxDao }, { uid }, { scheduled++ })
        assertFalse(queue.queueForOwner("timer", fix, "owner")); assertEquals(0, db.outboxDao.count()); assertEquals(0, scheduled)
    }
    @Test fun `account changing during suspended medical lookup aborts before enqueue`() = runBlocking {
        val queue = OutboxQueue({ db.outboxDao }, { uid }, { scheduled++ }, medicalForAlert = { uid = "other"; null })
        assertFalse(queue.queueForOwner("timer", fix, "owner")); assertEquals(0, db.outboxDao.count()); assertEquals(0, scheduled)
    }
}
