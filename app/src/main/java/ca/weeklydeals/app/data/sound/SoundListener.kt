package ca.weeklydeals.app.data.sound

import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * The listening loop (backlog 11.2): reads the microphone in half-window hops, classifies a
 * sliding window of [SoundClassifier.windowSamples], and hands the scores to [detector].
 *
 * Windows quieter than [minRms] are not classified at all. Gunshots, breaking glass and crashes
 * are loud, so this skips almost every window in a quiet room and saves battery.
 *
 * Audio is only held in memory, one window at a time; nothing is recorded, stored or uploaded.
 * [run] blocks its thread on the microphone, so call it from `Dispatchers.IO`. It returns only by
 * cancellation or by throwing [AudioInputException].
 */
class SoundListener(
    private val input: AudioInput,
    private val classifier: SoundClassifier,
    private val detector: SoundDetector,
    private val clock: () -> Long = System::currentTimeMillis,
    private val minRms: Float = DEFAULT_MIN_RMS,
) {
    suspend fun run(onDetection: suspend (SoundDetection) -> Unit) {
        val window = FloatArray(classifier.windowSamples)
        val hop = (window.size / 2).coerceAtLeast(1)
        var filled = 0
        detector.reset()
        input.start(classifier.sampleRate)
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                if (filled == window.size) {
                    // Slide by one hop: the newest half of the window becomes its first half.
                    System.arraycopy(window, hop, window, 0, window.size - hop)
                    filled = window.size - hop
                }
                val read = input.read(window, filled, window.size - filled)
                if (read <= 0) continue
                filled += read
                if (filled < window.size) continue
                if (rms(window) < minRms) continue
                val scores = classifier.classify(window)
                detector.onScores(scores, clock())?.let { onDetection(it) }
            }
        } finally {
            input.stop()
            // The window held live microphone audio.
            window.fill(0f)
        }
    }

    companion object {
        /** About -40 dBFS: well above a quiet room, well below a slammed door. */
        const val DEFAULT_MIN_RMS = 0.01f

        fun rms(samples: FloatArray): Float {
            if (samples.isEmpty()) return 0f
            var sum = 0.0
            for (sample in samples) sum += sample * sample
            return sqrt(sum / samples.size).toFloat()
        }
    }
}
