package ca.weeklydeals.app.data.sound

import java.util.Locale

/**
 * Hears one fixed phrase in mono 16-bit PCM (backlog 39.3). [VoskKeywordSpotter] is the real one;
 * this seam lets [TriggerPhraseDetector] and [MicrophoneListener] run in tests without Vosk.
 */
interface KeywordSpotter : AutoCloseable {
    /** Samples per second it expects. */
    val sampleRate: Int

    /** Feeds the first [length] samples of [pcm]; true when the phrase has just been heard. */
    fun accept(pcm: ShortArray, length: Int): Boolean

    /** Forgets half-heard words, so one utterance is not matched twice. */
    fun reset()

    override fun close()
}

/**
 * Pure helpers for the survivor's trigger phrase (saved by 39.2 in `PrivateSettingsStore`):
 * normalising it, building the recogniser grammar and matching what the recogniser heard.
 * Unit tested without a model.
 */
object TriggerPhrases {
    /** Vosk's word for anything outside the grammar. */
    const val UNKNOWN = "[unk]"

    private val whitespace = Regex("\\s+")
    private val resultText = Regex("\"(?:text|partial)\"\\s*:\\s*\"([^\"]*)\"")

    /** Lower case with single spaces, as the English model's words are written. */
    fun normalise(text: String): String =
        text.trim().lowercase(Locale.ROOT).split(whitespace).filter { it.isNotEmpty() }.joinToString(" ")

    /**
     * The JSON grammar that limits recognition to the phrase: the whole phrase, each of its words
     * on its own, and [UNKNOWN]. Any other speech then comes out as [UNKNOWN] instead of being
     * forced onto the phrase, and saying only one of its words does not count as the phrase.
     */
    fun grammar(phrase: String): String {
        val normal = normalise(phrase)
        val entries = (listOf(normal) + normal.split(' ')).distinct() + UNKNOWN
        return entries.joinToString(prefix = "[", postfix = "]", separator = ", ") { quote(it) }
    }

    /** The words in a Vosk result (`{"text": ...}`) or partial result (`{"partial": ...}`). */
    fun recognizedText(json: String): String? = resultText.find(json)?.groupValues?.get(1)

    /**
     * True when [heard] contains the whole [phrase], word for word and in order. Other words around
     * it (usually [UNKNOWN]) are allowed, so "[unk] purple umbrella" matches "purple umbrella";
     * "purple [unk] umbrella" or "purple umbrellas" do not.
     */
    fun matches(heard: String, phrase: String): Boolean {
        val target = normalise(phrase).split(' ').filter { it.isNotEmpty() }
        if (target.isEmpty()) return false
        val words = normalise(heard).split(' ')
        if (words.size < target.size) return false
        return (0..words.size - target.size).any { start -> target.indices.all { words[start + it] == target[it] } }
    }

    private fun quote(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}

/**
 * Converts the first [length] float samples (-1 to 1, as [AudioInput] gives them) to 16-bit PCM,
 * which Vosk expects, clipping anything out of range.
 */
fun toPcm16(samples: FloatArray, length: Int, out: ShortArray) {
    for (i in 0 until length) {
        out[i] = (samples[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
    }
}

/**
 * Decides when the trigger phrase was said (backlog 39.3). After a match nothing is reported for
 * [cooldownMillis], like [SoundDetector], so repeating the phrase starts one alert, not several.
 * Audio keeps flowing to the spotter during the cooldown, because speech recognition needs it to
 * stay in step.
 *
 * Nothing heard is logged or kept. Not thread safe: one listener loop feeds it.
 */
class TriggerPhraseDetector(
    private val spotter: KeywordSpotter,
    private val cooldownMillis: Long = DEFAULT_COOLDOWN_MS,
) : AutoCloseable {
    private var lastMatchAt: Long? = null

    val sampleRate: Int get() = spotter.sampleRate

    /** Feeds [length] samples taken at [now]; true when this is a new match. */
    fun onAudio(pcm: ShortArray, length: Int, now: Long): Boolean {
        if (!spotter.accept(pcm, length)) return false
        // The rest of the same utterance must not match again.
        spotter.reset()
        val last = lastMatchAt
        if (last != null && now - last < cooldownMillis) return false
        lastMatchAt = now
        return true
    }

    /** Forgets half-heard words and the cooldown, e.g. when listening restarts. */
    fun reset() {
        spotter.reset()
        lastMatchAt = null
    }

    override fun close() {
        spotter.close()
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS = 30_000L
    }
}
