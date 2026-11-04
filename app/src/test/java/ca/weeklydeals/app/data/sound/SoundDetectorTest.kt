package ca.weeklydeals.app.data.sound

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SoundDetectorTest {

    private fun scores(vararg pairs: Pair<String, Float>) = pairs.map { SoundScore(it.first, it.second) }

    @Test
    fun `a gunshot above its threshold is detected`() {
        val detector = SoundDetector()
        val detection = detector.onScores(scores("Gunshot, gunfire" to 0.8f), now = 1_000L)
        assertEquals(SoundDetection(SoundCategory.GUNSHOT, 0.8f, 1_000L), detection)
    }

    @Test
    fun `shattering glass and a crash map to their categories`() {
        assertEquals(
            SoundCategory.GLASS_BREAK,
            SoundDetector().onScores(scores("Shatter" to 0.5f), 0L)?.category,
        )
        assertEquals(
            SoundCategory.CRASH,
            SoundDetector().onScores(scores("Smash, crash" to 0.6f), 0L)?.category,
        )
    }

    @Test
    fun `scores below threshold, unknown labels and NaN are ignored`() {
        val detector = SoundDetector()
        assertNull(detector.onScores(scores("Gunshot, gunfire" to 0.2f), 0L))
        assertNull(detector.onScores(scores("Speech" to 0.99f, "Music" to 0.9f), 1L))
        assertNull(detector.onScores(scores("Shatter" to Float.NaN), 2L))
        assertNull(detector.onScores(emptyList(), 3L))
    }

    @Test
    fun `clinking glass needs more confidence than shattering`() {
        assertNull(SoundDetector().onScores(scores("Glass" to 0.3f), 0L))
        assertNotNull(SoundDetector().onScores(scores("Shatter" to 0.3f), 0L))
    }

    @Test
    fun `the category clearing its threshold by the widest margin wins`() {
        val detection = SoundDetector().onScores(
            scores("Glass" to 0.55f, "Gunshot, gunfire" to 0.9f, "Smash, crash" to 0.4f),
            0L,
        )
        assertEquals(SoundCategory.GUNSHOT, detection?.category)
    }

    @Test
    fun `nothing more is reported during the cooldown, then detection resumes`() {
        val detector = SoundDetector(cooldownMillis = 30_000)
        assertNotNull(detector.onScores(scores("Gunshot, gunfire" to 0.9f), 0L))
        assertNull(detector.onScores(scores("Gunshot, gunfire" to 0.9f), 500L))
        assertNull(detector.onScores(scores("Shatter" to 0.9f), 29_999L))
        assertNotNull(detector.onScores(scores("Shatter" to 0.9f), 30_000L))
    }

    @Test
    fun `with two hits required, a lone hit is not enough but two close hits are`() {
        val detector = SoundDetector(hitsRequired = 2, hitWindowMillis = 3_000)
        assertNull(detector.onScores(scores("Shatter" to 0.5f), 0L))
        // Too late to pair with the first hit.
        assertNull(detector.onScores(scores("Shatter" to 0.6f), 5_000L))
        val detection = detector.onScores(scores("Smash, crash" to 0.9f), 6_000L)
        assertEquals(SoundDetection(SoundCategory.CRASH, 0.9f, 6_000L), detection)
    }

    @Test
    fun `reset clears the cooldown`() {
        val detector = SoundDetector()
        assertNotNull(detector.onScores(scores("Gunshot, gunfire" to 0.9f), 0L))
        detector.reset()
        assertNotNull(detector.onScores(scores("Gunshot, gunfire" to 0.9f), 1L))
    }

    @Test
    fun `explosion and fireworks labels are not listened for`() {
        assertNull(SoundDetector().onScores(scores("Explosion" to 0.99f, "Fireworks" to 0.9f, "Burst, pop" to 0.9f), 0L))
    }

    @Test
    fun `every rule label is one of the model's labels`() {
        // The exact spellings from yamnet_label_list.txt in assets/yamnet.tflite.
        val modelLabels = setOf(
            "Gunshot, gunfire", "Machine gun", "Fusillade", "Cap gun",
            "Glass", "Shatter", "Smash, crash", "Breaking",
        )
        assertEquals(modelLabels, SoundLabels.labels.toSet())
    }
}
