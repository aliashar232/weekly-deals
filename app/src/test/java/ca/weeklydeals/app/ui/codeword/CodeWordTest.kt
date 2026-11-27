package ca.weeklydeals.app.ui.codeword

import ca.weeklydeals.app.data.local.entity.ContactEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CodeWordTest {
    private fun contact(id: String, name: String, priority: Int) =
        ContactEntity(id = id, name = name, phoneE164 = "+17805550100", relationship = "Friend", priority = priority)

    @Test fun clean_trims_and_collapses_spaces() {
        assertEquals("blue heron", CodeWord.clean("  blue    heron "))
    }

    @Test fun too_short_or_too_long_is_rejected() {
        assertNull(CodeWord.clean(" a "))
        assertNull(CodeWord.clean(""))
        assertNull(CodeWord.clean("x".repeat(CodeWord.MAX_LENGTH + 1)))
        assertEquals("ab", CodeWord.clean("ab"))
    }

    @Test fun contacts_are_ranked_by_priority_then_name() {
        val ranked = CodeWord.ranked(listOf(contact("1", "Zed", 1), contact("2", "Amy", 1), contact("3", "Bo", 0)))
        assertEquals(listOf("3", "2", "1"), ranked.map { it.id })
    }

    @Test fun share_text_fills_name_and_word() {
        val text = CodeWord.shareText("Hi %1\$s, our word is %2\$s.", "Sam", "blue heron")
        assertEquals("Hi Sam, our word is blue heron.", text)
    }
}
