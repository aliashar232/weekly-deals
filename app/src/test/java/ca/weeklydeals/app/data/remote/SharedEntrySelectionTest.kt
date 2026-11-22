package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.local.entity.NoteType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedEntrySelectionTest {
    private val original = SharedEntry(
        "fictional-id", NoteType.NOTE, "Private title", "Private first line. Please call at six!\nA second detail\nLast line",
    )

    @Test fun previewContainsOnlyChosenTextInSourceOrderAndOmitsTitle() {
        val sentences = shareableSentences(original.body)
        assertEquals(listOf("Private first line.", "Please call at six!", "A second detail", "Last line"), sentences)
        val preview = checkNotNull(original.excerpt(sentences, linkedSetOf(3, 1)))
        assertEquals("Please call at six!\nLast line", preview.body)
        assertEquals("", preview.title)
        assertEquals(original.id, preview.id)
        assertEquals(original.type, preview.type)
        assertTrue(preview.isExcerpt)
        assertFalse(original.isExcerpt)
        assertEquals("Private title", original.title)
    }

    @Test fun blankInvalidOrStaleSelectionNeverFallsBackToFullText() {
        val sentences = shareableSentences(original.body)
        assertNull(original.excerpt(sentences, emptySet()))
        assertNull(original.excerpt(sentences, setOf(-1)))
        assertNull(original.excerpt(sentences, setOf(0, sentences.size)))
        assertNull(original.excerpt(listOf("Replaced body"), setOf(0)))
        assertNull(original.copy(body = "Changed after preview.").excerpt(sentences, setOf(0)))
        assertTrue(shareableSentences(" \r\n\t\n").isEmpty())
    }

    @Test fun repeatedSentencesAndMultilineUnicodeKeepTheirOwnPositions() {
        val entry = original.copy(body = "Repeated\r\nRepeated\r\nQuébec 🍁")
        val parts = shareableSentences(entry.body)
        assertEquals(listOf("Repeated", "Repeated", "Québec 🍁"), parts)
        assertEquals("Repeated\nQuébec 🍁", entry.excerpt(parts, setOf(1, 2))?.body)
    }
}
