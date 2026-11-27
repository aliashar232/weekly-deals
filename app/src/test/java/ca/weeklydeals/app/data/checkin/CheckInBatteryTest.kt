package ca.weeklydeals.app.data.checkin

import ca.weeklydeals.app.data.location.LocationReading
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckInBatteryTest {
    private var now = 1_000_000L
    private val fix = LocationReading(53.5, -113.5, 20.0, 900_000L)
    private val store = object : CheckInStorage {
        var value: CheckInPlan? = null
        override fun read() = value
        override fun write(plan: CheckInPlan?) { value = plan }
    }
    private val scheduler = object : CheckInScheduler {
        override fun canSchedule() = true
        override fun schedule(plan: CheckInPlan) = Unit
        override fun cancel(id: String) = Unit
    }
    private val reminder = object : CheckInReminder {
        override fun show() = true
        override fun hide() = Unit
    }
    private val sends = mutableListOf<Triple<String, LocationReading?, String>>()
    private var queued = true
    private fun coordinator() = CheckInCoordinator(store, scheduler, reminder, { "survivor-a" }, { fix },
        { id, location, owner -> sends += Triple(id, location, owner); queued }, { now }, { "timer-1" })

    @Test fun destination_is_saved_trimmed_and_capped() = runTest {
        val c = coordinator(); c.start(15, "", "  Maya's place ")
        assertEquals("Maya's place", c.state.value!!.destination)
    }

    @Test(expected = IllegalArgumentException::class)
    fun too_long_destination_is_rejected() = runTest {
        coordinator().start(15, "", "x".repeat(CheckInCoordinator.MAX_DESTINATION + 1))
    }

    @Test fun low_battery_sends_the_last_location_alert_once() = runTest {
        val c = coordinator(); c.start(30, "")
        assertTrue(c.onBattery(15, charging = false))
        assertTrue(c.onBattery(14, charging = false))
        assertEquals(1, sends.size)
        assertEquals("timer-1-battery", sends[0].first)
        assertEquals(fix, sends[0].second)
        assertTrue(c.state.value!!.lowBatteryAlerted)
    }

    @Test fun battery_above_fifteen_percent_or_charging_sends_nothing() = runTest {
        val c = coordinator(); c.start(30, "")
        c.onBattery(16, charging = false)
        c.onBattery(3, charging = true)
        assertTrue(sends.isEmpty())
        assertFalse(c.state.value!!.lowBatteryAlerted)
    }

    @Test fun no_active_check_in_means_no_battery_alert() = runTest {
        coordinator().onBattery(2, charging = false)
        assertTrue(sends.isEmpty())
    }

    @Test fun failed_queue_is_retried_later() = runTest {
        val c = coordinator(); c.start(30, "")
        queued = false
        assertFalse(c.onBattery(12, charging = false))
        assertFalse(c.state.value!!.lowBatteryAlerted)
        queued = true
        assertTrue(c.onBattery(12, charging = false))
        assertTrue(c.state.value!!.lowBatteryAlerted)
        assertEquals(2, sends.size)
    }

    @Test fun checked_in_plan_does_not_alert() = runTest {
        val c = coordinator(); c.start(30, ""); c.checkIn()
        c.onBattery(1, charging = false)
        assertTrue(sends.isEmpty())
    }

    @Test fun threshold_is_fifteen_percent() {
        assertEquals(15, CheckInCoordinator.LOW_BATTERY_PERCENT)
        assertTrue(CheckInCoordinator.isLowBattery(15, false))
        assertFalse(CheckInCoordinator.isLowBattery(16, false))
        assertFalse(CheckInCoordinator.isLowBattery(10, true))
    }

    @Test fun battery_update_id_is_recognised_so_it_is_not_sent_as_a_crisis_sos() {
        assertTrue(CheckInCoordinator.isLowBatteryAlertId("timer-1-battery"))
        assertFalse(CheckInCoordinator.isLowBatteryAlertId("timer-1"))
    }

    @Test fun repeated_low_readings_across_the_receiver_and_worker_send_once() = runTest {
        val c = coordinator(); c.start(30, "")
        repeat(5) { c.onBattery(14 - it, charging = false) }
        assertEquals(1, sends.size)
    }
}
