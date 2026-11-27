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
}
