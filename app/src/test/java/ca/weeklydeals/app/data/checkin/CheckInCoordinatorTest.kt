package ca.weeklydeals.app.data.checkin

import ca.weeklydeals.app.data.location.LocationReading
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class CheckInCoordinatorTest {
    private var now = 1_000_000L
    private var uid: String? = "survivor-a"
    private var fix: LocationReading? = LocationReading(53.5, -113.5, 20.0, 900_000L)
    private val store = object : CheckInStorage {
        var value: CheckInPlan? = null
        override fun read() = value
        override fun write(plan: CheckInPlan?) { value = plan }
    }
    private val scheduler = object : CheckInScheduler {
        var allowed = true; var fail = false
        val booked = mutableListOf<String>(); val cancelled = mutableListOf<String>()
        override fun canSchedule() = allowed
        override fun schedule(plan: CheckInPlan) { if (fail) error("schedule failed"); booked += plan.id }
        override fun cancel(id: String) { cancelled += id }
    }
    private val reminder = object : CheckInReminder {
        var enabled = true; var shown = 0; var hidden = 0
        override fun show(): Boolean { shown++; return enabled }
        override fun hide() { hidden++ }
    }
    private val sends = mutableListOf<Triple<String, LocationReading?, String>>()
    private var queued = true
    private fun coordinator() = CheckInCoordinator(store, scheduler, reminder, { uid }, { fix },
        { id, location, owner -> sends += Triple(id, location, owner); queued }, { now }, { "timer-1" })

    @Test fun `starting a two minute timer saves private note and original location time`() = runTest {
        val c = coordinator(); c.start(2, "  Private appointment  ")
        val p = c.state.value!!
        assertEquals(now + 120_000, p.dueAt); assertEquals(now + 60_000, p.remindAt)
        assertEquals("Private appointment", p.note); assertEquals(900_000, p.location!!.recordedAt)
        assertEquals(listOf("timer-1"), scheduler.booked)
        assertTrue(sends.isEmpty()); assertFalse(p.toString().contains("Private appointment"))
    }
    @Test fun `reminder runs before deadline once and does not send SOS`() = runTest {
        val c = coordinator(); c.start(2, "secret")
        now += 59_999; c.tick("timer-1"); assertEquals(0, reminder.shown)
        now++; c.tick("timer-1"); c.tick("timer-1")
        assertEquals(1, reminder.shown); assertTrue(c.state.value!!.reminded); assertTrue(sends.isEmpty())
    }
    @Test fun `on time check in cancels alarms and even stale callbacks never send`() = runTest {
        val c = coordinator(); c.start(2, "secret"); now += 119_999
        assertTrue(c.checkIn()); now += 50_000; c.tick("timer-1")
        assertEquals(CheckInPhase.CHECKED_IN, c.state.value!!.phase)
        assertEquals(listOf("timer-1"), scheduler.cancelled); assertTrue(sends.isEmpty())
    }
    @Test fun `cancel before deadline sends nothing`() = runTest {
        val c = coordinator(); c.start(2, "secret"); assertTrue(c.cancel()); now += 200_000; c.tick("timer-1")
        assertEquals(CheckInPhase.CANCELLED, c.state.value!!.phase); assertTrue(sends.isEmpty())
    }
    @Test fun `missed check in queues exactly once with the existing location and owner`() = runTest {
        val c = coordinator(); c.start(2, "not sent anywhere"); now += 120_000
        assertTrue(c.tick("timer-1")); assertTrue(c.tick("timer-1")); assertTrue(c.recover())
        assertEquals(listOf(Triple("timer-1", fix, "survivor-a")), sends)
        assertEquals(CheckInPhase.SOS_QUEUED, c.state.value!!.phase)
    }
    @Test fun `checking in exactly at deadline cannot suppress a due SOS`() = runTest {
        val c = coordinator(); c.start(2, ""); now += 120_000
        val results = listOf(async { c.checkIn() }, async { c.tick("timer-1") }, async { c.tick("timer-1") }).awaitAll()
        assertFalse(results.first()); assertEquals(1, sends.size)
    }
    @Test fun `a different account never inherits a timer note or SOS`() = runTest {
        val c = coordinator(); c.start(2, "secret"); uid = "trusted-b"; now += 120_000
        c.tick("timer-1"); assertNull(c.state.value); assertNull(store.value); assertTrue(sends.isEmpty())
    }
    @Test fun `sign out cancels immediately even when the owner signs back in before deadline`() = runTest {
        val c = coordinator(); c.start(2, "secret"); c.accountChanged(null); now += 120_000
        c.tick("timer-1"); assertTrue(sends.isEmpty()); assertNull(store.value)
    }
    @Test fun `restart restores an active timer and an overdue timer queues once`() = runTest {
        coordinator().start(2, "secret"); val reopened = coordinator()
        reopened.recover(); assertEquals(CheckInPhase.ACTIVE, reopened.state.value!!.phase)
        now += 120_000; coordinator().recover(); assertEquals(1, sends.size)
        coordinator().recover(); assertEquals(1, sends.size)
    }
    @Test fun `failed local queue retries with the same id and never claims delivery`() = runTest {
        val c = coordinator(); c.start(2, ""); now += 120_000; queued = false
        assertFalse(c.tick("timer-1")); assertEquals(CheckInPhase.ACTIVE, c.state.value!!.phase)
        queued = true; assertTrue(c.tick("timer-1"))
        assertEquals(listOf("timer-1", "timer-1"), sends.map { it.first })
        assertEquals(CheckInPhase.SOS_QUEUED, c.state.value!!.phase)
    }
    @Test fun `newer saved location replaces the snapshot and keeps the fix timestamp`() = runTest {
        val c = coordinator(); c.start(2, "")
        val newer = LocationReading(54.0, -114.0, 30.0, now + 50_000)
        c.recordLocation(newer); c.recordLocation(fix!!); now += 120_000; c.tick("timer-1")
        assertEquals(newer, sends.single().second)
    }
    @Test fun `missing location and blocked notifications do not prevent SOS`() = runTest {
        fix = null; reminder.enabled = false
        val c = coordinator(); c.start(2, ""); now += 60_000; c.tick("timer-1"); now += 60_000; c.tick("timer-1")
        assertNull(sends.single().second)
    }
    @Test fun `invalid fields unavailable alarms or signed out account cannot arm`() = runTest {
        val c = coordinator()
        listOf(0, 1441).forEach { assertTrue(runCatching { c.start(it, "") }.isFailure) }
        assertTrue(runCatching { c.start(2, "x".repeat(241)) }.isFailure)
        scheduler.allowed = false; assertTrue(runCatching { c.start(2, "") }.isFailure)
        scheduler.allowed = true; uid = null; assertTrue(runCatching { c.start(2, "") }.isFailure)
        assertNull(store.value); assertTrue(scheduler.booked.isEmpty())
    }
    @Test fun `scheduling failure rolls back without falsely claiming an active timer`() = runTest {
        scheduler.fail = true; val c = coordinator()
        assertTrue(runCatching { c.start(2, "") }.isFailure)
        assertNull(store.value); assertNull(c.state.value); assertTrue(sends.isEmpty())
    }
    @Test fun `another start and stale callback cannot change the active timer`() = runTest {
        val c = coordinator(); c.start(2, "first")
        assertTrue(runCatching { c.start(30, "second") }.isFailure)
        now += 120_000; c.tick("older-timer")
        assertTrue(sends.isEmpty()); assertEquals("first", c.state.value!!.note)
    }
    @Test fun `erase clears durable state and cancels pending work`() = runTest {
        val c = coordinator(); c.start(2, "secret"); c.clear(); now += 120_000; c.tick("timer-1")
        assertNull(store.value); assertNull(c.state.value); assertTrue(sends.isEmpty())
    }

    @Test fun `a fix from an old accounts repository cannot overwrite the current timer`() = runTest {
        val c = coordinator(); c.start(2, "")
        c.recordLocation(LocationReading(1.0, 2.0, 3.0, now + 60_000), "another-owner")
        assertEquals(fix, c.state.value!!.location)
    }
}
