package ca.weeklydeals.app.data.sound

/**
 * Decides when classifier scores amount to an emergency sound (backlog 11.2). Pure logic, so it
 * is unit tested without a microphone or model.
 *
 * A window counts as a hit when any label in [rules] reaches its threshold; the category whose
 * score clears its threshold by the widest margin wins. [hitsRequired] hits within
 * [hitWindowMillis] make a detection. After a detection nothing is reported for
 * [cooldownMillis], so one incident (several shots, a long crash) starts one alert.
 *
 * Not thread safe: one listener loop feeds it.
 */
class SoundDetector(
    private val rules: Map<String, SoundLabels.Rule> = SoundLabels.rules,
    private val hitsRequired: Int = 1,
    private val hitWindowMillis: Long = 3_000,
    private val cooldownMillis: Long = 30_000,
) {
    init {
        require(hitsRequired >= 1) { "hitsRequired must be at least 1" }
    }

    private val recentHits = ArrayDeque<Pair<Long, SoundDetection>>()
    private var lastDetectionAt: Long? = null

    /** Feeds one window's scores taken at [now]; returns a detection or null. */
    fun onScores(scores: List<SoundScore>, now: Long): SoundDetection? {
        val last = lastDetectionAt
        if (last != null && now - last < cooldownMillis) return null

        val hit = strongestHit(scores, now) ?: return null
        recentHits.addLast(now to hit)
        while (recentHits.isNotEmpty() && now - recentHits.first().first > hitWindowMillis) {
            recentHits.removeFirst()
        }
        if (recentHits.size < hitsRequired) return null

        val detection = recentHits.maxBy { it.second.confidence }.second
        recentHits.clear()
        lastDetectionAt = now
        return detection.copy(detectedAt = now)
    }

    /** Forgets past hits and the cooldown, e.g. when listening restarts. */
    fun reset() {
        recentHits.clear()
        lastDetectionAt = null
    }

    private fun strongestHit(scores: List<SoundScore>, now: Long): SoundDetection? {
        var best: SoundDetection? = null
        var bestMargin = 0f
        for (score in scores) {
            val rule = rules[score.label] ?: continue
            if (score.score.isNaN() || score.score < rule.threshold) continue
            val margin = score.score - rule.threshold
            if (best == null || margin > bestMargin) {
                best = SoundDetection(rule.category, score.score, now)
                bestMargin = margin
            }
        }
        return best
    }
}
