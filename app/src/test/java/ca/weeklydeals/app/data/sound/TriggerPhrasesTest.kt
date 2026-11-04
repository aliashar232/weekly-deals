package ca.weeklydeals.app.data.sound

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerPhrasesTest {

    @Test
    fun `normalise lowercases and collapses spaces`() {
        assertEquals("purple umbrella", TriggerPhrases.normalise("  Purple \t UMBRELLA \n"))
        assertEquals("", TriggerPhrases.normalise("   "))
    }

    @Test
    fun `grammar holds the phrase, its words and unk`() {
        assertEquals(
            "[\"purple umbrella\", \"purple\", \"umbrella\", \"[unk]\"]",
            TriggerPhrases.grammar("Purple  Umbrella"),
        )
    }

    @Test
    fun `grammar lists a one-word phrase once`() {
        assertEquals("[\"pineapple\", \"[unk]\"]", TriggerPhrases.grammar("Pineapple"))
    }

    @Test
    fun `grammar escapes quotes and backslashes`() {
        assertEquals("[\"a\\\"b\\\\\", \"[unk]\"]", TriggerPhrases.grammar("a\"b\\"))
    }

    @Test
    fun `recognized text is read from final and partial results`() {
        assertEquals("purple umbrella", TriggerPhrases.recognizedText("{\n  \"text\" : \"purple umbrella\"\n}"))
        assertEquals("[unk] purple", TriggerPhrases.recognizedText("{\n  \"partial\" : \"[unk] purple\"\n}"))
        assertEquals("", TriggerPhrases.recognizedText("{\"text\" : \"\"}"))
        assertNull(TriggerPhrases.recognizedText("{}"))
    }

    @Test
    fun `the whole phrase matches, alone or between unknown words`() {
        assertTrue(TriggerPhrases.matches("purple umbrella", "Purple Umbrella"))
        assertTrue(TriggerPhrases.matches("[unk] purple umbrella [unk]", "purple umbrella"))
        assertTrue(TriggerPhrases.matches("PURPLE   umbrella", "purple umbrella"))
    }

    @Test
    fun `part of the phrase, other words or a different order do not match`() {
        assertFalse(TriggerPhrases.matches("purple", "purple umbrella"))
        assertFalse(TriggerPhrases.matches("umbrella purple", "purple umbrella"))
        assertFalse(TriggerPhrases.matches("purple [unk] umbrella", "purple umbrella"))
        assertFalse(TriggerPhrases.matches("purple umbrellas", "purple umbrella"))
        assertFalse(TriggerPhrases.matches("[unk]", "purple umbrella"))
        assertFalse(TriggerPhrases.matches("", "purple umbrella"))
        assertFalse(TriggerPhrases.matches("anything", "   "))
    }

    @Test
    fun `float samples become clipped 16-bit pcm`() {
        val out = ShortArray(5)
        toPcm16(floatArrayOf(0f, 1f, -1f, 2f, 0.5f), 5, out)
        assertArrayEquals(shortArrayOf(0, 32767, -32767, 32767, 16383), out)
    }

    @Test
    fun `only the given length is converted`() {
        val out = ShortArray(3) { 7 }
        toPcm16(floatArrayOf(1f, 1f, 1f), 1, out)
        assertArrayEquals(shortArrayOf(32767, 7, 7), out)
    }
}
