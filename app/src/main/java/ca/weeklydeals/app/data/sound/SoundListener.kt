package ca.weeklydeals.app.data.sound

import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * The listening loop for emergency sounds alone (backlog 11.2): reads the microphone in
 * half-window hops, classifies a sliding window of [SoundClassifier.windowSamples], and hands the
 * scores to [detector]. A thin wrapper over [MicrophoneListener] with only a [SoundWindow].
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
        MicrophoneListener(
            input = input,
            sound = SoundWindow(classifier, detector, clock, minRms),
            phrase = null,
            sampleRate = classifier.sampleRate,
            clock = clock,
        ).run(onSound = onDetection)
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

/**
 * The sound-detection half of [MicrophoneListener] (backlog 11.2): a sliding window of
 * [SoundClassifier.windowSamples] that moves forward by half a window. Each full window louder than
 * [minRms] is classified and its scores go to [detector].
 */
class SoundWindow(
    private val classifier: SoundClassifier,
    private val detector: SoundDetector,
    private val clock: () -> Long = System::currentTimeMillis,
    private val minRms: Float = SoundListener.DEFAULT_MIN_RMS,
) {
    private val window = FloatArray(classifier.windowSamples)
    private val hop = (window.size / 2).coerceAtLeast(1)
    private var filled = 0

    val sampleRate: Int get() = classifier.sampleRate

    /** The most samples [wanted] ever asks for. */
    val size: Int get() = window.size

    /**
     * How many samples to read next: the rest of the window. A full window first slides by one
     * hop, so its newest half becomes its first half.
     */
    fun wanted(): Int {
        if (filled == window.size) {
            System.arraycopy(window, hop, window, 0, window.size - hop)
            filled = window.size - hop
        }
        return window.size - filled
    }

    /** Appends up to [wanted] samples; returns a detection or null. */
    fun accept(samples: FloatArray, count: Int): SoundDetection? {
        val taken = minOf(count, window.size - filled)
        System.arraycopy(samples, 0, window, filled, taken)
        filled += taken
        if (filled < window.size) return null
        if (SoundListener.rms(window) < minRms) return null
        return detector.onScores(classifier.classify(window), clock())
    }

    /** Empties the window and the detector's memory, e.g. when listening restarts. */
    fun reset() {
        clear()
        detector.reset()
    }

    /** Zeroes the window, which held live microphone audio. */
    fun clear() {
        window.fill(0f)
        filled = 0
    }
}

/**
 * The one microphone loop (backlog 11.2 and 39.3). Android lets only one recording use the
 * microphone usefully at a time, so emergency sounds ([sound]) and the trigger phrase ([phrase])
 * share this loop and the same stream: every chunk read goes to both. Either may be null, not both.
 *
 * With sound detection on, chunks follow [SoundWindow]'s hops (about half a second); with only the
 * phrase, they are [PHRASE_CHUNK_SAMPLES] long. The phrase detector gets the chunk as 16-bit PCM.
 *
 * Audio is only held in memory, one chunk or window at a time, and zeroed when the loop ends;
 * nothing is recorded, stored, logged or uploaded. [run] blocks its thread on the microphone, so
 * call it from `Dispatchers.IO`. It returns only by cancellation or by throwing
 * [AudioInputException].
 */
class MicrophoneListener(
    private val input: AudioInput,
    private val sound: SoundWindow?,
    private val phrase: TriggerPhraseDetector?,
    private val sampleRate: Int = SAMPLE_RATE,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    init {
        require(sound != null || phrase != null) { "Nothing to listen for" }
        require(sound == null || sound.sampleRate == sampleRate) { "Sound model sample rate differs" }
        require(phrase == null || phrase.sampleRate == sampleRate) { "Speech model sample rate differs" }
    }

    suspend fun run(
        onSound: suspend (SoundDetection) -> Unit = {},
        onPhrase: suspend () -> Unit = {},
    ) {
        val chunk = FloatArray(sound?.size ?: PHRASE_CHUNK_SAMPLES)
        val pcm = ShortArray(if (phrase != null) chunk.size else 0)
        sound?.reset()
        phrase?.reset()
        input.start(sampleRate)
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val wanted = sound?.wanted() ?: chunk.size
                val read = input.read(chunk, 0, wanted)
                if (read <= 0) continue
                if (phrase != null) {
                    toPcm16(chunk, read, pcm)
                    if (phrase.onAudio(pcm, read, clock())) onPhrase()
                }
                sound?.accept(chunk, read)?.let { onSound(it) }
            }
        } finally {
            input.stop()
            // Both buffers held live microphone audio.
            chunk.fill(0f)
            pcm.fill(0)
            sound?.clear()
        }
    }

    companion object {
        const val SAMPLE_RATE = 16_000

        /** 0.1 s: short enough that the phrase is caught soon after it is said. */
        const val PHRASE_CHUNK_SAMPLES = 1_600
    }
}
