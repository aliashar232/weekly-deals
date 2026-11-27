package ca.weeklydeals.app.ui.callout

import ca.weeklydeals.app.data.local.entity.ContactEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallMeOutTest {
    private val default = "Hey, can you call me in 5 min? Need to step out."

    private fun contact(id: String, name: String, priority: Int, phone: String = "+17805550100") =
        ContactEntity(id = id, name = name, phoneE164 = phone, relationship = "Friend", priority = priority)

    @Test fun empty_text_falls_back_to_the_default() {
        assertEquals(default, CallMeOut.buildMessage("   ", default))
    }

    @Test fun edited_text_is_kept_and_trimmed() {
        assertEquals("Call me please", CallMeOut.buildMessage("  Call me please \n", default))
    }

    @Test fun long_text_is_capped() {
        assertEquals(CallMeOut.MAX_MESSAGE_LENGTH, CallMeOut.buildMessage("a".repeat(1000), default).length)
    }

    @Test fun sms_uri_keeps_plus_and_digits_only() {
        assertEquals("smsto:+17805550100", CallMeOut.smsUri("+1 (780) 555-0100"))
        assertEquals("smsto:7805550100", CallMeOut.smsUri("780-555-0100"))
        assertNull(CallMeOut.smsUri("no number"))
    }

    @Test fun contacts_are_ranked_by_priority_then_name() {
        val ranked = CallMeOut.rankedContacts(
            listOf(contact("c", "Zed", 2), contact("a", "Bea", 1), contact("b", "Amy", 1)),
        )
        assertEquals(listOf("b", "a", "c"), ranked.map { it.id })
    }

    @Test fun contacts_without_a_number_are_left_out() {
        val ranked = CallMeOut.rankedContacts(listOf(contact("a", "Amy", 1, phone = ""), contact("b", "Bea", 2)))
        assertEquals(listOf("b"), ranked.map { it.id })
    }

    @Test fun selecting_finds_the_contact_or_nothing() {
        val list = listOf(contact("a", "Amy", 1), contact("b", "Bea", 2, phone = ""))
        assertEquals("a", CallMeOut.selectContact(list, "a")?.id)
        assertNull(CallMeOut.selectContact(list, "b"))
        assertNull(CallMeOut.selectContact(list, "zzz"))
        assertNull(CallMeOut.selectContact(list, null))
    }
}
