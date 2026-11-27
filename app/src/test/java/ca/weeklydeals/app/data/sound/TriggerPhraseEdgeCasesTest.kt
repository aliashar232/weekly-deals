package ca.weeklydeals.app.data.sound

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerPhraseEdgeCasesTest {
    @Test
    fun `normalise handles unicode and very long input`() {
        val input = " \t${"WORD ".repeat(2_000)}CAFÉ\n"
        assertEquals("${"word ".repeat(2_000)}café", TriggerPhrases.normalise(input))
    }

    @Test
    fun `grammar preserves unicode and removes repeated words`() {
        assertEquals(
            "[\"café café café\", \"café\", \"[unk]\"]",
            TriggerPhrases.grammar("Café café CAFÉ"),
        )
        assertEquals("[\"\", \"[unk]\"]", TriggerPhrases.grammar(" \t\n"))
    }

    @Test
    fun `recognized text preserves long unicode values and rejects incomplete json`() {
        val text = "Café 🍁".repeat(1_000)
        assertEquals(text, TriggerPhrases.recognizedText("{\"partial\":\"$text\"}"))
        assertNull(TriggerPhrases.recognizedText("{\"notText\":\"purple umbrella\"}"))
        assertNull(TriggerPhrases.recognizedText("{\"text\":\"unterminated}"))
    }

    @Test
    fun `matching finds exact words at either end of a long transcript`() {
        val surrounding = "[unk] ".repeat(1_000)
        assertTrue(TriggerPhrases.matches("${surrounding}need help $surrounding", "NEED   HELP"))
        assertFalse(TriggerPhrases.matches("${surrounding}xneed help helper", "need help"))
    }

    @Test
    fun `pcm conversion handles empty input and leaves cells beyond length untouched`() {
        val empty = ShortArray(0)
        toPcm16(FloatArray(0), 0, empty)
        assertArrayEquals(ShortArray(0), empty)

        val samples = FloatArray(4_096) { if (it % 2 == 0) 1f else -1f }
        val output = ShortArray(4_100) { 7 }
        toPcm16(samples, samples.size, output)
        assertEquals(Short.MAX_VALUE, output[0])
        assertEquals((-Short.MAX_VALUE).toShort(), output[1])
        assertEquals((-Short.MAX_VALUE).toShort(), output[4_095])
        assertTrue(output.drop(4_096).all { it == 7.toShort() })
    }

    @Test
    fun `detector forwards an empty audio chunk and exposes the spotter rate`() {
        val spotter = EmptyChunkSpotter()
        val detector = TriggerPhraseDetector(spotter)
        assertEquals(22_050, detector.sampleRate)
        assertTrue(detector.onAudio(ShortArray(0), length = 0, now = 0))
        assertEquals(listOf(0), spotter.lengths)
        assertEquals(1, spotter.resets)
    }

    private class EmptyChunkSpotter : KeywordSpotter {
        override val sampleRate = 22_050
        val lengths = mutableListOf<Int>()
        var resets = 0
        override fun accept(pcm: ShortArray, length: Int): Boolean {
            lengths += length
            return true
        }
        override fun reset() { resets++ }
        override fun close() = Unit
    }
}
