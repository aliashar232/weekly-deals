package ca.weeklydeals.app.data.sound

/** The emergency sounds the detector listens for (backlog 11.2). */
enum class SoundCategory(val label: String) {
    GUNSHOT("Gunshot"),
    GLASS_BREAK("Breaking glass"),
    CRASH("Crash"),
}

/** One classifier output: a YAMNet class name and its score from 0 to 1. */
data class SoundScore(val label: String, val score: Float)

/** A sound the detector accepted as an emergency. [confidence] is the winning score. */
data class SoundDetection(
    val category: SoundCategory,
    val confidence: Float,
    /** Epoch milliseconds. */
    val detectedAt: Long,
)

/**
 * Which YAMNet classes count as which [SoundCategory], and the score each must reach.
 *
 * The names are the model's own labels (`yamnet_label_list.txt` inside `assets/yamnet.tflite`).
 * Thresholds were tuned on real recordings run through this exact model (see
 * `docs/saad/sound-detection-spike.md`): 63 of 101 SESA gunshot clips and 36 of 40 ESC-50
 * glass-break clips are detected, against false alarms on 8 of 169 SESA everyday clips, no
 * sirens, and some can openings and fireworks (the cancel countdown covers those).
 * "Explosion" is left out: it fires on a third of everyday clips. "Glass" alone also scores
 * for clinking glasses, so it needs more confidence than "Shatter".
 */
object SoundLabels {
    data class Rule(val category: SoundCategory, val threshold: Float)

    val rules: Map<String, Rule> = mapOf(
        "Gunshot, gunfire" to Rule(SoundCategory.GUNSHOT, 0.35f),
        "Machine gun" to Rule(SoundCategory.GUNSHOT, 0.35f),
        "Fusillade" to Rule(SoundCategory.GUNSHOT, 0.35f),
        "Cap gun" to Rule(SoundCategory.GUNSHOT, 0.40f),
        "Shatter" to Rule(SoundCategory.GLASS_BREAK, 0.25f),
        "Glass" to Rule(SoundCategory.GLASS_BREAK, 0.40f),
        "Smash, crash" to Rule(SoundCategory.CRASH, 0.35f),
        "Breaking" to Rule(SoundCategory.CRASH, 0.25f),
    )

    /** Passed to the classifier as its allowlist, so it only scores the classes above. */
    val labels: List<String> get() = rules.keys.toList()
}
