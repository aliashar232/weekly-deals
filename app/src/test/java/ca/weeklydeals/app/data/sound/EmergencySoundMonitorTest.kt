package ca.weeklydeals.app.data.sound

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The detector (11.2) feeds Production's countdown (11.3): what `SoundAlertService` does, with a
 * fake microphone and classifier in place of the real ones.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EmergencySoundMonitorTest {

    /** Plays [chunks] in order, then throws to end the loop, like a microphone taken away. */
    private class ScriptedInput(private val chunks: List<FloatArray>) : AudioInput {
        private var next = 0
        var stopped = false

        override fun start(sampleRate: Int) = Unit

        override fun read(buffer: FloatArray, offset: Int, length: Int): Int {
            if (next == chunks.size) throw AudioInputException("end of script")
            val chunk = chunks[next++]
            val count = minOf(length, chunk.size)
            chunk.copyInto(buffer, offset, 0, count)
            return count
        }

        override fun stop() {
            stopped = true
        }
    }

    /** Scores a gunshot for every loud window, as YAMNet does for a real one. */
    private class GunshotClassifier : SoundClassifier {
        override val sampleRate = 16_000
        override val windowSamples = 8

        override fun classify(window: FloatArray): List<SoundScore> =
            if (window.any { it >= 0.5f }) listOf(SoundScore("Gunshot, gunfire", 0.9f)) else emptyList()

        override fun close() = Unit
    }

    private fun chunk(value: Float) = FloatArray(8) { value }

    private fun TestScope.countdown(onSend: () -> Unit) = SoundAlertCountdown(
        backgroundScope,
        send = { onSend(); true },
        clock = { testScheduler.currentTime },
    )

    /** Runs the listener until the scripted input ends. */
    private suspend fun listen(input: AudioInput, onEmergencySoundDetected: () -> Boolean) {
        try {
            listenForEmergencies(
                SoundListener(input, GunshotClassifier(), SoundDetector(), clock = { 0L }),
                onEmergencySoundDetected,
            )
        } catch (e: AudioInputException) {
            // End of script.
        }
    }

    @Test
    fun `a detected gunshot reaches onEmergencySoundDetected and starts the countdown`() = runTest {
        var sent = 0
        val countdown = countdown { sent++ }
        var detections = 0
        val input = ScriptedInput(listOf(chunk(0.1f), chunk(0.9f)))

        listen(input) {
            detections++
            countdown.onSoundDetected()
        }
        runCurrent()

        assertEquals(1, detections)
        assertEquals(SoundAlertState.Counting(endsAtMillis = SoundAlertCountdown.COUNTDOWN_MS), countdown.state.value)
        assertEquals("nothing is sent while the survivor can still cancel", 0, sent)
        assertTrue("the microphone is released when listening ends", input.stopped)

        advanceTimeBy(SoundAlertCountdown.COUNTDOWN_MS + 1)
        assertEquals(1, sent)
        assertEquals(SoundAlertState.CoolingDown, countdown.state.value)
    }

    @Test
    fun `quiet audio never starts the countdown`() = runTest {
        val countdown = countdown {}
        var detections = 0

        listen(ScriptedInput(List(5) { chunk(0.001f) })) {
            detections++
            countdown.onSoundDetected()
        }
        runCurrent()

        assertEquals(0, detections)
        assertEquals(SoundAlertState.Idle, countdown.state.value)
    }

    @Test
    fun `stopping the listener does not cancel a running countdown`() = runTest {
        var sent = 0
        val countdown = countdown { sent++ }

        // The input ends right after the gunshot: the same as the service stopping the microphone.
        listen(ScriptedInput(listOf(chunk(0.9f)))) { countdown.onSoundDetected() }
        runCurrent()
        assertTrue(countdown.state.value is SoundAlertState.Counting)

        advanceTimeBy(SoundAlertCountdown.COUNTDOWN_MS + 1)
        assertEquals(1, sent)
    }
}
