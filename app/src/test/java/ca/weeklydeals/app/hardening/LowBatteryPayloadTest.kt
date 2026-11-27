package ca.weeklydeals.app.hardening

import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.outbox.SosPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LowBatteryPayloadTest {
    private val fix = LocationReading(53.5, -113.5, 20.0, 900_000L)

    @Test fun lowBatteryFlagSurvivesJson() {
        val back = SosPayload.fromJson(SosPayload("u", fix, null, lastKnown = true, lowBattery = true).toJson())
        assertTrue(back.lowBattery)
        assertTrue(back.lastKnown)
        assertEquals(fix, back.reading)
    }

    @Test fun ordinaryAlertIsNotMarkedLowBattery() {
        assertFalse(SosPayload.fromJson(SosPayload("u", fix).toJson()).lowBattery)
    }
}
