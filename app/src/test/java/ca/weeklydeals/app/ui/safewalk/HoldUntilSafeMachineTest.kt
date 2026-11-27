package ca.weeklydeals.app.ui.safewalk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldUntilSafeMachineTest {
    private val machine = HoldUntilSafeMachine(countdownMillis = 10_000)

    @Test fun holding_does_nothing_however_long() {
        machine.fingerDown()
        assertEquals(HoldState.Holding, machine.state)
        assertFalse(machine.tick(1_000_000))
        assertEquals(HoldState.Holding, machine.state)
    }

    @Test fun lifting_starts_a_ten_second_countdown() {
        machine.fingerDown()
        machine.fingerUp(5_000)
        assertEquals(HoldState.Countdown(15_000), machine.state)
        assertFalse(machine.tick(14_999))
    }

    @Test fun right_pin_cancels() {
        machine.fingerDown()
        machine.fingerUp(0)
        assertTrue(machine.pinChecked(true))
        assertEquals(HoldState.Idle, machine.state)
        assertFalse(machine.tick(20_000))
    }

    @Test fun wrong_pin_keeps_counting_and_still_fires() {
        machine.fingerDown()
        machine.fingerUp(0)
        assertFalse(machine.pinChecked(false))
        assertEquals(HoldState.Countdown(10_000), machine.state)
        assertTrue(machine.tick(10_000))
    }

    @Test fun expiry_fires_once() {
        machine.fingerDown()
        machine.fingerUp(0)
        assertTrue(machine.tick(10_000))
        assertFalse(machine.tick(10_001))
        assertFalse(machine.tick(99_000))
        assertEquals(HoldState.Fired, machine.state)
    }

    @Test fun pin_after_the_alert_started_changes_nothing() {
        machine.fingerDown()
        machine.fingerUp(0)
        machine.tick(10_000)
        assertFalse(machine.pinChecked(true))
        assertEquals(HoldState.Fired, machine.state)
    }

    @Test fun touching_again_during_countdown_does_not_cancel() {
        machine.fingerDown()
        machine.fingerUp(0)
        machine.fingerDown()
        assertEquals(HoldState.Countdown(10_000), machine.state)
    }

    @Test fun leaving_while_holding_sends_nothing() {
        machine.fingerDown()
        assertFalse(machine.leave())
        assertEquals(HoldState.Idle, machine.state)
        assertFalse(machine.tick(1_000_000))
    }

    @Test fun leaving_during_countdown_sends_once() {
        machine.fingerDown()
        machine.fingerUp(0)
        assertTrue(machine.leave())
        assertFalse(machine.leave())
        assertFalse(machine.tick(10_000))
    }

    @Test fun leaving_when_idle_sends_nothing() {
        assertFalse(machine.leave())
    }

    @Test fun can_start_again_after_cancel_or_reset() {
        machine.fingerDown()
        machine.fingerUp(0)
        machine.pinChecked(true)
        machine.fingerDown()
        assertEquals(HoldState.Holding, machine.state)
        machine.fingerUp(1_000)
        machine.tick(11_000)
        machine.reset()
        assertEquals(HoldState.Idle, machine.state)
    }

    @Test fun extend_adds_thirty_seconds_per_press() {
        machine.fingerDown(); machine.fingerUp(0)
        assertTrue(machine.extend(1_000))
        assertEquals(HoldState.Countdown(40_000, 1), machine.state)
        assertFalse(machine.tick(39_999))
        assertTrue(machine.tick(40_000))
    }

    @Test fun extend_stops_after_three_presses() {
        machine.fingerDown(); machine.fingerUp(0)
        assertTrue(machine.extend(1)); assertTrue(machine.extend(2)); assertTrue(machine.extend(3))
        assertFalse(machine.extend(4))
        assertEquals(HoldState.Countdown(100_000, 3), machine.state)
    }

    @Test fun extend_does_nothing_outside_a_running_countdown() {
        assertFalse(machine.extend(0))
        machine.fingerDown()
        assertFalse(machine.extend(0))
        machine.fingerUp(0)
        assertFalse(machine.extend(10_000))
        assertTrue(machine.tick(10_000))
        assertFalse(machine.extend(10_001))
    }

    @Test fun extend_still_fires_once_and_right_pin_still_cancels() {
        machine.fingerDown(); machine.fingerUp(0)
        machine.extend(1)
        assertTrue(machine.pinChecked(true))
        assertEquals(HoldState.Idle, machine.state)
    }

    @Test fun leaving_during_an_extended_countdown_still_sends_now() {
        machine.fingerDown(); machine.fingerUp(0)
        machine.extend(1)
        assertTrue(machine.leave())
        assertEquals(HoldState.Fired, machine.state)
    }
}
