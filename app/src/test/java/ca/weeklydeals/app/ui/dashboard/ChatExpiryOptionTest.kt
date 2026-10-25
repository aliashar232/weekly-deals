package ca.weeklydeals.app.ui.dashboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatExpiryOptionTest {
    @Test fun `off keeps new messages without an expiry`() {
        assertNull(ChatExpiryOption.OFF.expiresAt(1_000L))
    }

    @Test fun `each timer is measured from the send time`() {
        assertEquals(3_601_000L, ChatExpiryOption.ONE_HOUR.expiresAt(1_000L))
        assertEquals(86_401_000L, ChatExpiryOption.ONE_DAY.expiresAt(1_000L))
        assertEquals(604_801_000L, ChatExpiryOption.SEVEN_DAYS.expiresAt(1_000L))
    }
}
