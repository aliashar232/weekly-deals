package ca.weeklydeals.app.data.sound

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SoundListenerTest {

    /** Plays [chunks] in order, then throws to end the loop. */
    private class ScriptedInput(private val chunks: List<FloatArray>) : AudioInput {
        var started = false
        var stopped = false
        private var next = 0

        override fun start(sampleRate: Int) {
            started = true
        }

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

    /** Reports a gunshot whenever the window's first sample is loud; records each window. */
    private class FakeClassifier(override val windowSamples: Int) : SoundClassifier {
        override val sampleRate = 16_000
        val windows = mutableListOf<FloatArray>()
        var closed = false

        override fun classify(window: FloatArray): List<SoundScore> {
            windows += window.copyOf()
            return if (window.any { it >= 0.5f }) listOf(SoundScore("Gunshot, gunfire", 0.9f)) else emptyList()
        }

        override fun close() {
            closed = true
        }
    }

    private fun chunk(size: Int, value: Float) = FloatArray(size) { value }

    @Test
    fun `classifies sliding windows with a half-window hop and reports a detection`() = runTest {
        val classifier = FakeClassifier(windowSamples = 8)
        val input = ScriptedInput(
            listOf(chunk(8, 0.1f), chunk(4, 0.2f), chunk(4, 0.9f)),
        )
        val detections = mutableListOf<SoundDetection>()
        val listener = SoundListener(input, classifier, SoundDetector(), clock = { 42L }, minRms = 0.05f)

        try {
            listener.run { detections += it }
            fail("the scripted input ends with an exception")
        } catch (e: AudioInputException) {
            // End of script.
        }

        assertEquals(3, classifier.windows.size)
        assertTrue(classifier.windows[0].all { it == 0.1f })
        // The second window keeps the newest half of the first and adds the new hop.
        assertTrue(classifier.windows[1].take(4).all { it == 0.1f })
        assertTrue(classifier.windows[1].drop(4).all { it == 0.2f })
        assertEquals(listOf(SoundDetection(SoundCategory.GUNSHOT, 0.9f, 42L)), detections)
        assertTrue(input.started)
        assertTrue(input.stopped)
    }

    @Test
    fun `quiet windows are never classified`() = runTest {
        val classifier = FakeClassifier(windowSamples = 8)
        val input = ScriptedInput(listOf(chunk(8, 0.001f), chunk(4, 0.001f)))
        val listener = SoundListener(input, classifier, SoundDetector(), minRms = 0.01f)

        try {
            listener.run { }
        } catch (e: AudioInputException) {
            // End of script.
        }

        assertTrue(classifier.windows.isEmpty())
        assertTrue(input.stopped)
    }

    @Test
    fun `cancelling from the detection callback stops the microphone`() = runTest {
        val classifier = FakeClassifier(windowSamples = 4)
        val input = ScriptedInput(List(10) { chunk(4, 0.9f) })
        val listener = SoundListener(input, classifier, SoundDetector())

        try {
            listener.run { throw CancellationException("stop") }
            fail("expected cancellation")
        } catch (e: CancellationException) {
            // Expected.
        }
        assertTrue(input.stopped)
    }

    @Test
    fun `rms of a constant signal is its magnitude`() {
        assertEquals(0.5f, SoundListener.rms(FloatArray(10) { -0.5f }), 1e-6f)
        assertEquals(0f, SoundListener.rms(FloatArray(0)), 0f)
    }
}
