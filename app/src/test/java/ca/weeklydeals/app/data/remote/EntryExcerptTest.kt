package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.local.entity.NoteType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryExcerptTest {
    private fun entry(body: String) = SharedEntry("entry-1", NoteType.NOTE, "Private title", body)

    @Test
    fun `empty and whitespace-only bodies have no selectable text`() {
        for (body in listOf("", " \t\r\n", "\u2003\n\u3000")) {
            val sentences = shareableSentences(body)
            assertTrue(sentences.isEmpty())
            assertNull(entry(body).excerpt(sentences, emptySet()))
            assertNull(entry(body).excerpt(sentences, setOf(0)))
        }
    }

    @Test
    fun `blank lines unicode and punctuation remain separate selections`() {
        val body = " First sentence. Second!\r\n\r\nQuébec 🍁\n最後の行? "
        assertEquals(
            listOf("First sentence.", "Second!", "Québec 🍁", "最後の行?"),
            shareableSentences(body),
        )
    }

    @Test
    fun `selection indices outside the sentence boundaries are rejected`() {
        val original = entry("One.\nTwo.")
        val sentences = shareableSentences(original.body)
        assertEquals(2, sentences.size)
        for (selected in setOf(setOf(Int.MIN_VALUE), setOf(-1), setOf(2), setOf(Int.MAX_VALUE), setOf(0, 2))) {
            assertNull(original.excerpt(sentences, selected))
        }
    }

    @Test
    fun `very long unicode excerpts retain source order and leave the original unchanged`() {
        val longSentence = "é🍁".repeat(5_000)
        val original = entry("$longSentence\nLast line.")
        val sentences = shareableSentences(original.body)

        val excerpt = original.excerpt(sentences, linkedSetOf(1, 0))

        assertEquals("$longSentence\nLast line.", excerpt?.body)
        assertEquals("", excerpt?.title)
        assertTrue(excerpt?.isExcerpt == true)
        assertEquals("Private title", original.title)
        assertEquals("$longSentence\nLast line.", original.body)
    }
}
