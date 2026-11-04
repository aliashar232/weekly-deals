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
 * The shared microphone loop (11.2 + 39.3): one stream feeds both the sound window and the trigger
 * phrase, and both reach the same countdown (39.4), as `SoundAlertService` wires them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MicrophoneListenerTest {

    /** Plays [chunks] in order, then throws to end the loop, like a microphone taken away. */
    private class ScriptedInput(private val chunks: List<FloatArray>) : AudioInput {
        private var next = 0
        val requested = mutableListOf<Int>()
        var stopped = false

        override fun start(sampleRate: Int) = Unit

        override fun read(buffer: FloatArray, offset: Int, length: Int): Int {
            requested += length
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

    /** Scores a gunshot for every loud window. */
    private class GunshotClassifier(override val windowSamples: Int = 8) : SoundClassifier {
        override val sampleRate = 16_000
        var windows = 0

        override fun classify(window: FloatArray): List<SoundScore> {
            windows++
            return if (window.any { it >= 0.5f }) listOf(SoundScore("Gunshot, gunfire", 0.9f)) else emptyList()
        }

        override fun close() = Unit
    }

    /** "Hears" the phrase in any chunk whose samples are exactly 0.25 (8191 as PCM); records all audio. */
    private class PhraseSpotter : KeywordSpotter {
        override val sampleRate = 16_000
        val heard = mutableListOf<Short>()

        override fun accept(pcm: ShortArray, length: Int): Boolean {
            heard += pcm.take(length)
            return pcm.take(length).all { it == PHRASE_PCM }
        }

        override fun reset() = Unit
        override fun close() = Unit
    }

    private fun chunk(size: Int, value: Float) = FloatArray(size) { value }

    private suspend fun runUntilEnd(
        listener: MicrophoneListener,
        onSound: () -> Unit = {},
        onPhrase: () -> Unit = {},
    ) {
        try {
            listener.run(onSound = { onSound() }, onPhrase = { onPhrase() })
        } catch (e: AudioInputException) {
            // End of script.
        }
    }

    private fun TestScope.countdown(onSend: () -> Unit) = SoundAlertCountdown(
        backgroundScope,
        send = { onSend(); true },
        clock = { testScheduler.currentTime },
    )

    @Test
    fun `every chunk reaches both detectors from one stream`() = runTest {
        val classifier = GunshotClassifier()
        val spotter = PhraseSpotter()
        val input = ScriptedInput(listOf(chunk(8, 0.1f), chunk(4, 0.2f), chunk(4, 0.25f)))
        val listener = MicrophoneListener(
            input,
            SoundWindow(classifier, SoundDetector()),
            TriggerPhraseDetector(spotter),
            clock = { 0L },
        )
        var phrases = 0

        runUntilEnd(listener, onPhrase = { phrases++ })

        // Chunk sizes follow the sound window's half-window hops.
        assertEquals(listOf(8, 4, 4, 4), input.requested)
        assertEquals(3, classifier.windows)
        assertEquals("the phrase detector got all 16 samples as PCM", 16, spotter.heard.size)
        assertEquals(3276.toShort(), spotter.heard.first())
        assertEquals(1, phrases)
        assertTrue(input.stopped)
    }

    @Test
    fun `phrase only listening reads short chunks and needs no sound model`() = runTest {
        val spotter = PhraseSpotter()
        val size = MicrophoneListener.PHRASE_CHUNK_SAMPLES
        val input = ScriptedInput(listOf(chunk(size, 0.1f), chunk(size, 0.25f)))
        var phrases = 0

        runUntilEnd(MicrophoneListener(input, null, TriggerPhraseDetector(spotter)), onPhrase = { phrases++ })

        assertEquals(size, input.requested.first())
        assertEquals(1, phrases)
        assertTrue(input.stopped)
    }

    @Test
    fun `sound only listening never converts audio for speech`() = runTest {
        val classifier = GunshotClassifier()
        val input = ScriptedInput(listOf(chunk(8, 0.9f)))
        var sounds = 0

        runUntilEnd(MicrophoneListener(input, SoundWindow(classifier, SoundDetector()), null), onSound = { sounds++ })

        assertEquals(1, sounds)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a listener needs something to listen for`() {
        MicrophoneListener(ScriptedInput(emptyList()), null, null)
    }

    @Test
    fun `the phrase starts the countdown once and sends one alert`() = runTest {
        var sent = 0
        val countdown = countdown { sent++ }
        var now = 0L
        // Said twice in a row: the detector's cooldown and the countdown both stop a second start.
        val input = ScriptedInput(List(3) { chunk(MicrophoneListener.PHRASE_CHUNK_SAMPLES, 0.25f) })
        val listener = MicrophoneListener(input, null, TriggerPhraseDetector(PhraseSpotter()), clock = { now++ })
        var started = 0

        try {
            listenForEmergencies(
                listener,
                onEmergencySoundDetected = { countdown.onSoundDetected() },
                onVoiceTriggerDetected = { countdown.onSoundDetected().also { if (it) started++ } },
            )
        } catch (e: AudioInputException) {
            // End of script.
        }
        runCurrent()

        assertEquals(1, started)
        assertTrue(countdown.state.value is SoundAlertState.Counting)
        assertEquals("nothing is sent while the survivor can still cancel", 0, sent)
        advanceTimeBy(SoundAlertCountdown.COUNTDOWN_MS + 1)
        assertEquals(1, sent)
    }

    @Test
    fun `a sound and the phrase heard together start one countdown`() = runTest {
        var sent = 0
        val countdown = countdown { sent++ }
        val input = ScriptedInput(listOf(chunk(8, 0.25f), chunk(4, 0.9f)))
        val listener = MicrophoneListener(
            input,
            SoundWindow(GunshotClassifier(), SoundDetector()),
            TriggerPhraseDetector(PhraseSpotter()),
            clock = { 0L },
        )
        val accepted = mutableListOf<Boolean>()

        try {
            listenForEmergencies(
                listener,
                onEmergencySoundDetected = { countdown.onSoundDetected().also { accepted += it } },
                onVoiceTriggerDetected = { countdown.onSoundDetected().also { accepted += it } },
            )
        } catch (e: AudioInputException) {
            // End of script.
        }
        runCurrent()

        assertEquals("phrase first, then the gunshot is ignored by the running countdown", listOf(true, false), accepted)
        advanceTimeBy(SoundAlertCountdown.COUNTDOWN_MS + 1)
        assertEquals(1, sent)
    }

    @Test
    fun `cancelling the countdown after a false trigger sends nothing`() = runTest {
        var sent = 0
        val countdown = countdown { sent++ }
        val input = ScriptedInput(listOf(chunk(MicrophoneListener.PHRASE_CHUNK_SAMPLES, 0.25f)))

        try {
            listenForEmergencies(
                MicrophoneListener(input, null, TriggerPhraseDetector(PhraseSpotter())),
                onEmergencySoundDetected = { false },
                onVoiceTriggerDetected = countdown::onSoundDetected,
            )
        } catch (e: AudioInputException) {
            // End of script.
        }
        assertTrue(countdown.cancel())
        advanceTimeBy(SoundAlertCountdown.COUNTDOWN_MS + 1)
        assertEquals(0, sent)
        assertEquals(SoundAlertState.Idle, countdown.state.value)
    }

    private companion object {
        /** 0.25 × 32767, truncated. */
        const val PHRASE_PCM: Short = 8191
    }
}
