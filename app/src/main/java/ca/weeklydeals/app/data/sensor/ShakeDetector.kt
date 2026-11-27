package ca.weeklydeals.app.data.sensor

import kotlin.math.sqrt

/**
 * Recognises a firm, deliberate shake from accelerometer samples (#123). Pure: no Android types,
 * so it is unit tested with made-up samples.
 *
 * A "peak" is one sample whose total acceleration is above [peakG] times gravity. Peaks closer
 * than [minGapMs] count once (one jolt shows up as several samples). A shake is [requiredPeaks]
 * peaks within [windowMs]; after one, the detector ignores input for [cooldownMs] so a long
 * shake cannot fire twice.
 */
class ShakeDetector(
    private val peakG: Double = DEFAULT_PEAK_G,
    private val requiredPeaks: Int = DEFAULT_PEAKS,
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val minGapMs: Long = DEFAULT_MIN_GAP_MS,
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
) {
    private val peaks = ArrayDeque<Long>()
    private var blockedUntil = Long.MIN_VALUE

    /** Feeds one accelerometer sample in m/s^2 taken at [timeMs]; true when a shake just completed. */
    fun onSample(timeMs: Long, x: Float, y: Float, z: Float): Boolean {
        if (timeMs < blockedUntil) return false
        val g = sqrt((x * x + y * y + z * z).toDouble()) / GRAVITY
        if (g <= peakG) return false
        if (peaks.isNotEmpty() && timeMs - peaks.last() < minGapMs) return false
        peaks.addLast(timeMs)
        while (peaks.isNotEmpty() && timeMs - peaks.first() > windowMs) peaks.removeFirst()
        if (peaks.size < requiredPeaks) return false
        peaks.clear()
        blockedUntil = timeMs + cooldownMs
        return true
    }

    fun reset() {
        peaks.clear()
        blockedUntil = Long.MIN_VALUE
    }

    companion object {
        const val GRAVITY = 9.80665
        const val DEFAULT_PEAK_G = 2.7
        const val DEFAULT_PEAKS = 3
        const val DEFAULT_WINDOW_MS = 1_200L
        const val DEFAULT_MIN_GAP_MS = 100L
        const val DEFAULT_COOLDOWN_MS = 3_000L
    }
}
