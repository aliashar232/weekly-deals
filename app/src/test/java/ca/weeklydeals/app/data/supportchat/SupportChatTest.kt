package ca.weeklydeals.app.data.supportchat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SupportChatTest {
    private fun turns(n: Int) = (1..n).map { ChatTurn(fromUser = it % 2 == 1, text = "m$it") }

    @Test fun history_keeps_only_the_last_six_turns() {
        val trimmed = SupportChat.trimHistory(turns(10))
        assertEquals(6, trimmed.size)
        assertEquals("m5", trimmed.first().text)
        assertEquals("m10", trimmed.last().text)
    }

    @Test fun short_history_is_unchanged() {
        assertEquals(turns(3), SupportChat.trimHistory(turns(3)))
    }

    @Test fun payload_sends_only_the_last_six_turns_and_no_prompt_or_model() {
        val payload = SupportChat.callablePayload(turns(9))
        assertEquals(setOf("turns"), payload.keys)
        @Suppress("UNCHECKED_CAST")
        val sent = payload["turns"] as List<Map<String, Any>>
        assertEquals(6, sent.size)
        assertEquals(mapOf("fromUser" to false, "text" to "m4"), sent.first())
        assertEquals(mapOf("fromUser" to true, "text" to "m9"), sent.last())
    }

    @Test fun payload_caps_long_turns() {
        val sent = SupportChat.callablePayload(listOf(ChatTurn(false, "r".repeat(5000)), ChatTurn(true, "ok")))["turns"] as List<*>
        assertEquals(SupportChat.MAX_INPUT_LENGTH * 3, ((sent.first() as Map<*, *>)["text"] as String).length)
    }

    @Test fun filter_catches_identifying_details() {
        assertTrue(SupportChat.containsPersonalInfo("email me at sam@example.com"))
        assertTrue(SupportChat.containsPersonalInfo("my pin is 123456"))
        assertTrue(SupportChat.containsPersonalInfo("call 780-555-0142"))
        assertTrue(SupportChat.containsPersonalInfo("I live at 123 Main Street"))
        assertTrue(SupportChat.containsPersonalInfo("postal T5J 2R4"))
    }

    @Test fun filter_allows_ordinary_talk() {
        assertFalse(SupportChat.containsPersonalInfo("He checks my phone and controls the money."))
        assertFalse(SupportChat.containsPersonalInfo("It started 3 years ago and got worse in 2 months."))
        assertFalse(SupportChat.containsPersonalInfo("I have 12345 on my mind"))
    }
}
