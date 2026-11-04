package ca.weeklydeals.app.data.sound

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerPhraseDetectorTest {

    /** Hears the phrase whenever the chunk's first sample is loud. */
    private class FakeSpotter : KeywordSpotter {
        override val sampleRate = 16_000
        var resets = 0
        var closed = false
        var samplesHeard = 0

        override fun accept(pcm: ShortArray, length: Int): Boolean {
            samplesHeard += length
            return pcm[0] > 10_000
        }

        override fun reset() {
            resets++
        }

        override fun close() {
            closed = true
        }
    }

    private val phrase = ShortArray(4) { 20_000 }
    private val speech = ShortArray(4) { 100 }

    @Test
    fun `a match is reported and the spotter is reset`() {
        val spotter = FakeSpotter()
        val detector = TriggerPhraseDetector(spotter, cooldownMillis = 30_000)

        assertFalse(detector.onAudio(speech, 4, now = 0))
        assertTrue(detector.onAudio(phrase, 4, now = 1_000))
        assertEquals(1, spotter.resets)
    }

    @Test
    fun `repeats inside the cooldown are ignored but audio keeps flowing`() {
        val spotter = FakeSpotter()
        val detector = TriggerPhraseDetector(spotter, cooldownMillis = 30_000)

        assertTrue(detector.onAudio(phrase, 4, now = 0))
        assertFalse(detector.onAudio(phrase, 4, now = 10_000))
        assertFalse(detector.onAudio(phrase, 4, now = 29_999))
        assertTrue(detector.onAudio(phrase, 4, now = 30_000))
        assertEquals(16, spotter.samplesHeard)
    }

    @Test
    fun `reset clears the cooldown`() {
        val spotter = FakeSpotter()
        val detector = TriggerPhraseDetector(spotter, cooldownMillis = 30_000)

        assertTrue(detector.onAudio(phrase, 4, now = 0))
        detector.reset()
        assertTrue(detector.onAudio(phrase, 4, now = 1))
    }

    @Test
    fun `close closes the spotter`() {
        val spotter = FakeSpotter()
        TriggerPhraseDetector(spotter).close()
        assertTrue(spotter.closed)
    }
}
