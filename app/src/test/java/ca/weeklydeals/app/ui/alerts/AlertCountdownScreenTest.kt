package ca.weeklydeals.app.ui.alerts

import org.junit.Assert.assertEquals
import org.junit.Test

class AlertCountdownScreenTest {
    @Test fun `countdown rounds remaining partial seconds up`() {
        assertEquals(10, remainingAlertSeconds(11_000L, 1_000L))
        assertEquals(10, remainingAlertSeconds(11_000L, 1_001L))
        assertEquals(1, remainingAlertSeconds(11_000L, 10_999L))
    }

    @Test fun `expired countdown never goes negative`() {
        assertEquals(0, remainingAlertSeconds(11_000L, 11_000L))
        assertEquals(0, remainingAlertSeconds(11_000L, 20_000L))
    }
}
