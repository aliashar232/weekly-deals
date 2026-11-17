package ca.weeklydeals.app.data.fakecall

import org.junit.Assert.assertEquals
import org.junit.Test

class IncomingCallModelTest {
    private val model = IncomingCallModel("Mom", startedAtMillis = 10_000L, ringTimeoutMillis = 45_000L)

    @Test
    fun `it starts ringing`() {
        assertEquals(IncomingCallState(CallPhase.RINGING), model.state.value)
    }

    @Test
    fun `answering starts a timer that counts seconds`() {
        model.answer(nowMillis = 20_000L)
        assertEquals(CallPhase.IN_CALL, model.state.value.phase)

        model.tick(20_999L)
        assertEquals(0, model.state.value.elapsedSeconds)
        model.tick(83_000L)
        assertEquals(63, model.state.value.elapsedSeconds)
    }

    @Test
    fun `ending an answered call stops the timer`() {
        model.answer(20_000L)
        model.tick(30_000L)

        model.end()
        model.tick(90_000L)

        assertEquals(CallPhase.ENDED, model.state.value.phase)
        assertEquals(CallEndReason.HUNG_UP, model.state.value.endReason)
        assertEquals(10, model.state.value.elapsedSeconds)
    }

    @Test
    fun `declining ends the call`() {
        model.decline()

        assertEquals(IncomingCallState(CallPhase.ENDED, endReason = CallEndReason.DECLINED), model.state.value)
    }

    @Test
    fun `an unanswered call times out as missed`() {
        model.tick(54_999L)
        assertEquals(CallPhase.RINGING, model.state.value.phase)

        model.tick(55_000L)

        assertEquals(IncomingCallState(CallPhase.ENDED, endReason = CallEndReason.MISSED), model.state.value)
    }

    @Test
    fun `an answered call never times out`() {
        model.answer(20_000L)

        model.tick(10_000L + 600_000L)

        assertEquals(CallPhase.IN_CALL, model.state.value.phase)
    }

    @Test
    fun `answering after the call ended does nothing`() {
        model.decline()

        model.answer(12_000L)
        model.end()

        assertEquals(CallEndReason.DECLINED, model.state.value.endReason)
    }

    @Test
    fun `the timer reads as mm and ss`() {
        assertEquals("00:00", IncomingCallModel.formatDuration(0))
        assertEquals("01:05", IncomingCallModel.formatDuration(65))
        assertEquals("61:01", IncomingCallModel.formatDuration(3661))
    }
}
