package ca.weeklydeals.app.data.fakecall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class RecordingAlarms(var exactAllowed: Boolean = true) : FakeCallAlarms {
    data class Armed(val at: Long, val exact: Boolean, val caller: String)

    var armed: Armed? = null
    val rangNow = mutableListOf<String>()
    var cancels = 0

    override fun canScheduleExact() = exactAllowed
    override fun schedule(triggerAtMillis: Long, exact: Boolean, callerName: String) {
        armed = Armed(triggerAtMillis, exact, callerName)
    }
    override fun ringNow(callerName: String) { rangNow += callerName }
    override fun cancel() { cancels++; armed = null }
}

class FakeCallSchedulerTest {
    private var now = 1_000_000L
    private val alarms = RecordingAlarms()
    private val scheduler = FakeCallScheduler(alarms) { now }

    @Test
    fun `one minute and five minutes arm the alarm at the right time`() {
        scheduler.schedule("Mom", FakeCallDelay.IN_ONE_MINUTE)
        assertEquals(1_060_000L, alarms.armed?.at)

        scheduler.schedule("Work", FakeCallDelay.IN_FIVE_MINUTES)
        assertEquals(1_300_000L, alarms.armed?.at)
        assertEquals("Work", alarms.armed?.caller)
    }

    @Test
    fun `now rings immediately instead of arming an alarm`() {
        val result = scheduler.schedule("Sam", FakeCallDelay.NOW)

        assertEquals(listOf("Sam"), alarms.rangNow)
        assertNull(alarms.armed)
        assertEquals(1_000_000L, result.triggerAtMillis)
        assertNull(scheduler.scheduledAtMillis())
    }

    @Test
    fun `an exact alarm is used when exact alarms are allowed`() {
        val result = scheduler.schedule("Mom", FakeCallDelay.IN_ONE_MINUTE)

        assertTrue(result.exact)
        assertTrue(alarms.armed!!.exact)
    }

    @Test
    fun `an inexact alarm is used when exact alarms are not allowed`() {
        alarms.exactAllowed = false

        val result = scheduler.schedule("Mom", FakeCallDelay.IN_ONE_MINUTE)

        assertFalse(result.exact)
        assertFalse(alarms.armed!!.exact)
        assertFalse(scheduler.canScheduleExact())
    }

    @Test
    fun `the scheduled time is remembered until it passes`() {
        scheduler.schedule("Mom", FakeCallDelay.IN_ONE_MINUTE)
        assertEquals(1_060_000L, scheduler.scheduledAtMillis())

        now = 1_060_000L
        assertNull(scheduler.scheduledAtMillis())
    }

    @Test
    fun `cancel removes the alarm and the remembered time`() {
        scheduler.schedule("Mom", FakeCallDelay.IN_FIVE_MINUTES)

        scheduler.cancel()

        assertNull(alarms.armed)
        assertNull(scheduler.scheduledAtMillis())
        assertEquals(1, alarms.cancels)
    }

    @Test
    fun `scheduling again replaces the earlier call`() {
        scheduler.schedule("Mom", FakeCallDelay.IN_FIVE_MINUTES)
        scheduler.schedule("Sam", FakeCallDelay.IN_ONE_MINUTE)

        assertEquals(RecordingAlarms.Armed(1_060_000L, true, "Sam"), alarms.armed)
        assertEquals(1_060_000L, scheduler.scheduledAtMillis())
    }

    @Test
    fun `now clears an earlier waiting call`() {
        scheduler.schedule("Mom", FakeCallDelay.IN_FIVE_MINUTES)

        scheduler.schedule("Sam", FakeCallDelay.NOW)

        assertNull(alarms.armed)
        assertNull(scheduler.scheduledAtMillis())
    }

    @Test
    fun `the scheduled time survives a restart but not the caller name`() {
        val store = InMemoryFakeCallTimeStore()
        FakeCallScheduler(alarms, store) { now }.schedule("Mom", FakeCallDelay.IN_FIVE_MINUTES)

        val restarted = FakeCallScheduler(alarms, store) { now }

        assertEquals(1_300_000L, restarted.scheduledAtMillis())
        restarted.cancel()
        assertNull(store.read())
    }

    @Test
    fun `a stored time that has passed is cleared`() {
        val store = InMemoryFakeCallTimeStore().apply { write(999_999L) }

        assertNull(FakeCallScheduler(alarms, store) { now }.scheduledAtMillis())
        assertNull(store.read())
    }
}
