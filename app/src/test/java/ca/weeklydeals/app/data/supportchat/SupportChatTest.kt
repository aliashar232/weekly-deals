package ca.weeklydeals.app.data.supportchat

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test fun request_has_system_prompt_then_trimmed_turns() {
        val json = JSONObject(SupportChat.buildRequest(turns(9), "test-model"))
        assertEquals("test-model", json.getString("model"))
        val messages = json.getJSONArray("messages")
        assertEquals(7, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals("m4", messages.getJSONObject(1).getString("content"))
        assertEquals("user", messages.getJSONObject(6).getString("role"))
    }

    @Test fun system_prompt_covers_safety_rules_and_verified_numbers() {
        val prompt = SupportChat.SYSTEM_PROMPT
        assertTrue(prompt.contains("911"))
        assertTrue(prompt.contains("310-1818"))
        assertTrue(prompt.contains("legal advice"))
        assertTrue(prompt.contains("1-866-845-3425"))
        assertTrue(prompt.contains("SHORT-term"))
        assertTrue(prompt.contains("LONGER-term"))
    }

    @Test fun parses_a_normal_reply() {
        val body = """{"choices":[{"message":{"role":"assistant","content":"  I hear you.  "}}]}"""
        assertEquals("I hear you.", SupportChat.parseResponse(body))
    }

    @Test fun strips_thinking_blocks() {
        val body = """{"choices":[{"message":{"content":"<think>plan</think>Hello"}}]}"""
        assertEquals("Hello", SupportChat.parseResponse(body))
    }

    @Test fun bad_or_empty_responses_give_null() {
        assertNull(SupportChat.parseResponse("not json"))
        assertNull(SupportChat.parseResponse("""{"choices":[]}"""))
        assertNull(SupportChat.parseResponse("""{"choices":[{"message":{"content":"   "}}]}"""))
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
