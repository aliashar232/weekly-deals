package ca.weeklydeals.app.data.outbox

import androidx.room.Room
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.location.SosOutcome
import ca.weeklydeals.app.data.outbox.entity.OutboxKind
import ca.weeklydeals.app.data.outbox.entity.OutboxStatus
import ca.weeklydeals.app.data.satellite.CompactSos
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

// runBlocking, not runTest: Room's Flow emits on its own threads, which virtual time would skip.
@RunWith(RobolectricTestRunner::class)
class OutboxQueueTest {

    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), OutboxDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val dao = db.outboxDao
    private var uid: String? = "survivor-uid"
    private var scheduled = 0
    private val queue = OutboxQueue({ dao }, { uid }, { scheduled++ }, clock = { 5_000L })
    private val reading = LocationReading(53.5461, -113.4938, 12.0, 1_000L)

    @Test fun explicitMedicalConsentIsSnapshottedAtQueueTime() = runBlocking {
        var medical: Map<String, String>? = mapOf("notes" to "Test note")
        val medicalQueue = OutboxQueue({ dao }, { uid }, { scheduled++ }, medicalForAlert = { medical })
        assertTrue(medicalQueue.queue("medical-alert", null))
        medical = null
        assertEquals(mapOf("notes" to "Test note"), SosPayload.fromJson(dao.get("medical-alert")!!.payloadJson).medicalInfo)
        assertTrue(medicalQueue.queue("private-alert", null))
        assertEquals(null, SosPayload.fromJson(dao.get("private-alert")!!.payloadJson).medicalInfo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `an SOS is stored due now with its account and location, then the drain starts`() = runBlocking {
        assertTrue(queue.queue("alert-1", reading))

        val item = dao.get("alert-1")!!
        assertEquals(OutboxKind.SOS, item.kind)
        assertEquals(5_000L, item.nextAttemptAt)
        assertEquals(SosPayload("survivor-uid", reading), SosPayload.fromJson(item.payloadJson))
        assertEquals(1, scheduled)
    }

    @Test
    fun `queuing the same alert again keeps one item and makes it due now`() = runBlocking {
        queue.queue("alert-1", reading)
        dao.reschedule("alert-1", attempts = 3, nextAttemptAt = 999_999L)

        queue.queue("alert-1", reading)

        assertEquals(1, dao.count())
        assertEquals(5_000L, dao.get("alert-1")!!.nextAttemptAt)
        assertEquals(0, dao.get("alert-1")!!.attempts)
    }

    @Test
    fun `nothing is queued while signed out`() = runBlocking {
        uid = null

        assertFalse(queue.queue("alert-1", reading))
        assertFalse(queue.queueMessage("message-1", "conversation-1", "Q2lwaGVy"))

        assertEquals(0, dao.count())
        assertEquals(0, scheduled)
    }

    @Test
    fun `a message is stored with its ciphertext only`() = runBlocking {
        assertTrue(queue.queueMessage("message-1", "conversation-1", "Q2lwaGVy"))

        val item = dao.get("message-1")!!
        assertEquals(OutboxKind.MESSAGE, item.kind)
        assertEquals(MessagePayload("survivor-uid", "conversation-1", "Q2lwaGVy"), MessagePayload.fromJson(item.payloadJson))
    }

    @Test
    fun `a disappearing message is stored with its expiry`() = runBlocking {
        assertTrue(queue.queueMessage("message-1", "conversation-1", "Q2lwaGVy", expiresAt = 5_000L))

        val item = dao.get("message-1")!!
        assertEquals(MessagePayload("survivor-uid", "conversation-1", "Q2lwaGVy", 5_000L), MessagePayload.fromJson(item.payloadJson))
    }

    @Test
    fun `awaitOutcome reports delivered once the item leaves the outbox`() = runBlocking {
        queue.queue("alert-1", reading)

        val outcome = async { queue.awaitOutcome("alert-1", 5_000L) }
        delay(100)
        dao.delete("alert-1")

        assertEquals(SosOutcome.Delivered, outcome.await())
    }

    @Test
    fun `awaitOutcome reports refused and queued`() = runBlocking {
        queue.queue("alert-1", reading)
        queue.queue("alert-2", reading)
        dao.markFailed("alert-1")

        assertEquals(SosOutcome.Refused, queue.awaitOutcome("alert-1", 5_000L))
        assertEquals(SosOutcome.Queued, queue.awaitOutcome("alert-2", 200L))
    }

    @Test
    fun `refused items are handed over once and leave the outbox, pending ones stay`() = runBlocking {
        queue.queueMessage("message-1", "conversation-1", "Q2lwaGVy")
        queue.queueMessage("message-2", "conversation-1", "Q2lwaGVy")
        queue.queue("alert-1", reading)
        dao.markFailed("message-1")
        dao.markFailed("alert-1")

        assertEquals(listOf("message-1"), queue.takeRefusedIds(OutboxKind.MESSAGE))
        assertEquals(1, queue.takeRefused())
        assertEquals(emptyList<String>(), queue.takeRefusedIds(OutboxKind.MESSAGE))
        assertEquals(OutboxStatus.PENDING, dao.get("message-2")!!.status)
        assertEquals(1, dao.count())
    }

    // 47.2: the simulated satellite channel

    private val alertId = "0f8fad5b-d9cb-469f-a165-70867728950e"
    private var noCellNetwork = true
    private val satelliteQueue = OutboxQueue({ dao }, { uid }, { scheduled++ }, clock = { 5_000L },
        medicalForAlert = { mapOf("notes" to "Test note") }, needsSatellite = { noCellNetwork })

    @Test
    fun `without a cell network an SOS also queues a compact copy under the same alert id`() = runBlocking {
        assertTrue(satelliteQueue.queue(alertId, reading))

        assertEquals(OutboxKind.SOS, dao.get(alertId)!!.kind)
        val copy = dao.get(OutboxQueue.satelliteClientId(alertId))!!
        assertEquals(OutboxKind.SATELLITE_SOS, copy.kind)
        assertEquals(5_000L, copy.nextAttemptAt)
        val payload = SatelliteSosPayload.fromJson(copy.payloadJson)
        assertEquals(SatelliteSosPayload("survivor-uid", CompactSos(alertId, 53.5461, -113.4938, CompactSos.DEFAULT_MESSAGE)), payload)
        // Medical details stay with the full SOS only.
        assertFalse(copy.payloadJson.contains("Test note"))
        assertTrue(satelliteQueue.viaSatellite(alertId))
        assertEquals(1, scheduled)
    }

    @Test
    fun `a last known location is flagged on the full SOS and its compact copy`() = runBlocking {
        val cached = LocationReading(53.5461, -113.4938, 12.0, 1_800_000_000_000L)
        assertTrue(satelliteQueue.queue(alertId, cached, lastKnown = true))

        assertTrue(SosPayload.fromJson(dao.get(alertId)!!.payloadJson).lastKnown)
        val copy = SatelliteSosPayload.fromJson(dao.get(OutboxQueue.satelliteClientId(alertId))!!.payloadJson)
        assertEquals(1_800_000_000L, copy.sos.recordedAtSeconds)
    }

    @Test
    fun `without a location the last known flag is dropped`() = runBlocking {
        assertTrue(satelliteQueue.queue(alertId, null, lastKnown = true))

        assertFalse(SosPayload.fromJson(dao.get(alertId)!!.payloadJson).lastKnown)
    }

    @Test
    fun `with a cell network only the full SOS is queued`() = runBlocking {
        noCellNetwork = false

        assertTrue(satelliteQueue.queue(alertId, reading))

        assertEquals(1, dao.count())
        assertFalse(satelliteQueue.viaSatellite(alertId))
    }

    @Test
    fun `a failing network check or an id the copy cannot carry never stops the full SOS`() = runBlocking {
        val broken = OutboxQueue({ dao }, { uid }, { scheduled++ }, needsSatellite = { throw SecurityException("no access") })
        assertTrue(broken.queue(alertId, reading))
        assertTrue(satelliteQueue.queue("alert-1", reading))

        assertEquals(setOf(alertId, "alert-1"), setOf(dao.get(alertId)?.clientId, dao.get("alert-1")?.clientId))
        assertEquals(2, dao.count())
        assertFalse(satelliteQueue.viaSatellite("alert-1"))
    }

    @Test
    fun `the full SOS is sent before its satellite copy, and both before messages`() = runBlocking {
        queue.queueMessage("message-1", "conversation-1", "Q2lwaGVy")
        satelliteQueue.queue(alertId, reading)

        assertEquals(listOf(OutboxKind.SOS, OutboxKind.SATELLITE_SOS, OutboxKind.MESSAGE), dao.nextBatch(10_000L).map { it.kind })
    }

    // 47.3: the survivor's message in the compact copy

    private suspend fun satelliteMessageSent(): String? =
        SatelliteSosPayload.fromJson(dao.get(OutboxQueue.satelliteClientId(alertId))!!.payloadJson).sos.message

    private fun queueWithMessage(message: suspend () -> String?) =
        OutboxQueue({ dao }, { uid }, { scheduled++ }, needsSatellite = { noCellNetwork }, satelliteMessage = message)

    @Test
    fun `the compact copy carries the survivor's chosen message`() = runBlocking {
        assertTrue(queueWithMessage { "I can't talk. Please call 911 for me." }.queue(alertId, reading))

        assertEquals("I can't talk. Please call 911 for me.", satelliteMessageSent())
    }

    @Test
    fun `an unset, unsendable or unreadable message falls back to the default and the SOS still goes`() = runBlocking {
        val sources: List<suspend () -> String?> = listOf({ null }, { "say \"hi\"" }, { throw IllegalStateException("corrupt") })
        sources.forEach { source ->
            dao.clear()
            assertTrue(queueWithMessage(source).queue(alertId, reading))

            assertEquals(OutboxKind.SOS, dao.get(alertId)!!.kind)
            assertEquals(CompactSos.DEFAULT_MESSAGE, satelliteMessageSent())
        }
    }

    @Test
    fun `the message is not read when no satellite copy is needed`() = runBlocking {
        noCellNetwork = false
        var reads = 0

        assertTrue(queueWithMessage { reads++; "SOS" }.queue(alertId, reading))

        assertEquals(0, reads)
    }

    @Test
    fun `a refused satellite copy is dropped without being reported twice`() = runBlocking {
        satelliteQueue.queue(alertId, reading)
        dao.markFailed(alertId)
        dao.markFailed(OutboxQueue.satelliteClientId(alertId))

        assertEquals(1, satelliteQueue.takeRefused())
        assertEquals(0, dao.count())
    }
}
