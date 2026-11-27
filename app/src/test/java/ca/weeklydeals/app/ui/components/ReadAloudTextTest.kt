package ca.weeklydeals.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadAloudTextTest {
    @Test fun clean_collapses_whitespace_and_symbols() {
        assertEquals("Pack a bag Keep IDs", ReadAloudText.clean("  Pack a bag \n\n • Keep   IDs "))
    }

    @Test fun short_text_is_one_chunk() {
        assertEquals(listOf("Hello there."), ReadAloudText.chunks("Hello there."))
    }

    @Test fun empty_text_has_no_chunks() {
        assertTrue(ReadAloudText.chunks("   ").isEmpty())
    }

    @Test fun long_text_splits_on_sentences_within_the_limit() {
        val sentence = "This is a calm sentence. "
        val chunks = ReadAloudText.chunks(sentence.repeat(20), max = 100)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 100 })
        assertTrue(chunks.all { it.endsWith(".") })
        assertEquals(20, chunks.sumOf { c -> c.split(". ").size })
    }

    @Test fun unbroken_text_is_still_cut() {
        val chunks = ReadAloudText.chunks("a".repeat(250), max = 100)
        assertEquals(listOf(100, 100, 50), chunks.map { it.length })
    }
}
