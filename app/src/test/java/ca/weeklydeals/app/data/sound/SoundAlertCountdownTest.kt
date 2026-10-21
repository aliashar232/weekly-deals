package ca.weeklydeals.app.data.sound

import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SoundAlertCountdownTest {

    private var sent = 0
    private var send: suspend () -> Boolean = {
        sent++
        true
    }

    private fun TestScope.countdown() =
        SoundAlertCountdown(backgroundScope, send = { send() }, clock = { testScheduler.currentTime })

    private fun TestScope.advance(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun `the countdown is 10 seconds and the cooldown 5 minutes`() {
        assertEquals(10_000L, SoundAlertCountdown.COUNTDOWN_MS)
        assertEquals(300_000L, SoundAlertCountdown.COOLDOWN_MS)
    }

    @Test
    fun `sends one alert when the countdown ends`() = runTest {
        val alert = countdown()

        assertTrue(alert.onSoundDetected())
        assertEquals(SoundAlertState.Counting(endsAtMillis = 10_000L), alert.state.value)

        advance(9_999)
        assertEquals(0, sent)
        advance(1)
        assertEquals(1, sent)
        assertEquals(SoundAlertState.CoolingDown, alert.state.value)
    }

    @Test
    fun `cancel before the end sends nothing`() = runTest {
        val alert = countdown()
        alert.onSoundDetected()

        advance(5_000)
        assertTrue(alert.cancel())
        advance(60_000)

        assertEquals(0, sent)
        assertEquals(SoundAlertState.Idle, alert.state.value)
    }

    @Test
    fun `more sounds during a countdown neither restart nor extend it`() = runTest {
        val alert = countdown()
        alert.onSoundDetected()

        advance(5_000)
        assertFalse(alert.onSoundDetected())
        assertEquals(SoundAlertState.Counting(endsAtMillis = 10_000L), alert.state.value)
        advance(5_000)

        assertEquals(1, sent)
    }

    @Test
    fun `sounds are ignored during the cooldown, then start a new countdown`() = runTest {
        val alert = countdown()
        alert.onSoundDetected()
        advance(10_000)

        advance(299_999)
        assertFalse(alert.onSoundDetected())
        advance(1)
        assertEquals(SoundAlertState.Idle, alert.state.value)

        assertTrue(alert.onSoundDetected())
        advance(10_000)
        assertEquals(2, sent)
    }

    @Test
    fun `after a cancel the next sound starts a new countdown`() = runTest {
        val alert = countdown()
        alert.onSoundDetected()
        alert.cancel()

        assertTrue(alert.onSoundDetected())
        advance(10_000)

        assertEquals(1, sent)
    }

    @Test
    fun `cancel does nothing when no countdown is running`() = runTest {
        val alert = countdown()
        assertFalse(alert.cancel())

        alert.onSoundDetected()
        advance(10_000)
        assertFalse(alert.cancel())
        assertEquals(SoundAlertState.CoolingDown, alert.state.value)
    }

    @Test
    fun `a failed or throwing send never crashes and still cools down`() = runTest {
        send = { false }
        val alert = countdown()
        alert.onSoundDetected()
        advance(10_000)
        assertEquals(SoundAlertState.CoolingDown, alert.state.value)
        advance(300_000)

        send = { throw IllegalStateException("outbox unavailable") }
        alert.onSoundDetected()
        advance(10_000)
        assertEquals(SoundAlertState.CoolingDown, alert.state.value)
        advance(300_000)
        assertEquals(SoundAlertState.Idle, alert.state.value)
    }

    @Test
    fun `the state goes idle, counting, cooling down, idle`() = runTest {
        val alert = countdown()

        alert.state.test {
            assertEquals(SoundAlertState.Idle, awaitItem())
            alert.onSoundDetected()
            assertEquals(SoundAlertState.Counting(endsAtMillis = 10_000L), awaitItem())
            advance(10_000)
            assertEquals(SoundAlertState.CoolingDown, awaitItem())
            advance(300_000)
            assertEquals(SoundAlertState.Idle, awaitItem())
        }
    }
}
