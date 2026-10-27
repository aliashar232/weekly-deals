package ca.weeklydeals.app.data.sound

/** Scores one window of audio (16 kHz mono floats in [-1, 1]); a seam for tests. */
interface SoundClassifier : AutoCloseable {
    /** Samples per second the model expects. */
    val sampleRate: Int

    /** Samples in one window the model classifies. */
    val windowSamples: Int

    fun classify(window: FloatArray): List<SoundScore>

    override fun close()
}

/** A source of microphone samples; a seam so [SoundListener] runs in tests without hardware. */
interface AudioInput {
    /** Starts capturing at [sampleRate] Hz mono. Throws [AudioInputException] if it can't. */
    fun start(sampleRate: Int)

    /**
     * Blocks until up to [length] samples are written into [buffer] at [offset]; returns how many.
     * Throws [AudioInputException] when the input fails or was taken away.
     */
    fun read(buffer: FloatArray, offset: Int, length: Int): Int

    /** Stops and releases the input. Safe to call more than once. */
    fun stop()
}

class AudioInputException(message: String) : Exception(message)
