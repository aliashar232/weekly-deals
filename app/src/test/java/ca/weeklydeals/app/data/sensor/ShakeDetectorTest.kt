package ca.weeklydeals.app.data.sensor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShakeDetectorTest {
    private val g = ShakeDetector.GRAVITY.toFloat()

    /** A sample of [times] gravity along one axis. */
    private fun ShakeDetector.hit(timeMs: Long, times: Float) = onSample(timeMs, times * g, 0f, 0f)

    @Test
    fun `three firm peaks inside the window start a shake`() {
        val d = ShakeDetector()
        assertFalse(d.hit(0, 3.2f))
        assertFalse(d.hit(300, 3.0f))
        assertTrue(d.hit(700, 3.5f))
    }

    @Test
    fun `resting and walking never trigger`() {
        val d = ShakeDetector()
        var t = 0L
        repeat(500) {
            assertFalse(d.hit(t, if (it % 2 == 0) 1.0f else 1.8f))
            t += 20
        }
    }

    @Test
    fun `peaks just under the threshold do not count`() {
        val d = ShakeDetector()
        listOf(0L, 300L, 600L, 900L).forEach { assertFalse(d.hit(it, 2.6f)) }
    }

    @Test
    fun `peaks spread over more than the window do not trigger`() {
        val d = ShakeDetector()
        assertFalse(d.hit(0, 3f))
        assertFalse(d.hit(700, 3f))
        assertFalse(d.hit(1_500, 3f))
        // The first has aged out, so the window holds two.
        assertFalse(d.hit(2_100, 3f))
    }

    @Test
    fun `one jolt seen in several samples counts once`() {
        val d = ShakeDetector()
        assertFalse(d.hit(0, 3f))
        assertFalse(d.hit(20, 3.4f))
        assertFalse(d.hit(40, 3.1f))
        assertFalse(d.hit(60, 3.3f))
    }

    @Test
    fun `combined axes count as total acceleration`() {
        val d = ShakeDetector()
        val diag = 2.0f * g
        assertFalse(d.onSample(0, diag, diag, diag))
        assertFalse(d.onSample(300, diag, diag, diag))
        assertTrue(d.onSample(600, diag, diag, diag))
    }

    @Test
    fun `a long shake fires once, then again only after the cooldown`() {
        val d = ShakeDetector()
        var fired = 0
        var t = 0L
        repeat(30) { if (d.hit(t, 3.5f)) fired++; t += 150 }
        // 30 samples span 4.5 s; with a 3 s cooldown that is at most two shakes.
        assertTrue("fired $fired", fired in 1..2)
        val e = ShakeDetector()
        assertTrue(listOf(0L, 200L, 400L).map { e.hit(it, 3.5f) }.last())
        assertFalse(listOf(500L, 700L, 900L).map { e.hit(it, 3.5f) }.last())
        assertTrue(listOf(3_500L, 3_700L, 3_900L).map { e.hit(it, 3.5f) }.last())
    }

    @Test
    fun `reset forgets earlier peaks`() {
        val d = ShakeDetector()
        d.hit(0, 3f)
        d.hit(300, 3f)
        d.reset()
        assertFalse(d.hit(500, 3f))
    }
}
