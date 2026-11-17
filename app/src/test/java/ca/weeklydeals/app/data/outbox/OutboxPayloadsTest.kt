package ca.weeklydeals.app.data.outbox

import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.satellite.CompactSos
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OutboxPayloadsTest {

    private val reading = LocationReading(53.5461, -113.4938, 12.0, 1_000L)

    @Test
    fun `an SOS payload keeps the account and the location`() {
        val payload = SosPayload("survivor-uid", reading)

        assertEquals(payload, SosPayload.fromJson(payload.toJson()))
    }

    @Test
    fun `a last known SOS location keeps its flag, and older payloads read as fresh`() {
        val payload = SosPayload("survivor-uid", reading, lastKnown = true)
        assertEquals(payload, SosPayload.fromJson(payload.toJson()))

        val older = SosPayload("survivor-uid", reading).toJson()
        assertEquals(false, SosPayload.fromJson(older).lastKnown)
        assertEquals(false, older.contains("lastKnown"))
    }

    @Test
    fun `an SOS payload without a location reads back without one`() {
        val payload = SosPayload("survivor-uid", null)

        assertEquals(payload, SosPayload.fromJson(payload.toJson()))
    }

    @Test
    fun `a message payload keeps only ciphertext`() {
        val payload = MessagePayload("survivor-uid", "conversation-1", "Q2lwaGVydGV4dA==")

        assertEquals(payload, MessagePayload.fromJson(payload.toJson()))
    }

    @Test
    fun `a disappearing message payload keeps its expiry`() {
        val payload = MessagePayload("survivor-uid", "conversation-1", "Q2lwaGVydGV4dA==", 1_800_000_000_000L)

        assertEquals(payload, MessagePayload.fromJson(payload.toJson()))
    }

    @Test
    fun `a message queued before expiries existed reads back without one`() {
        val json = """{"senderUid":"survivor-uid","remoteConversationId":"conversation-1","ciphertext":"Q2lwaGVy"}"""

        assertEquals(MessagePayload("survivor-uid", "conversation-1", "Q2lwaGVy"), MessagePayload.fromJson(json))
    }

    @Test(expected = JSONException::class)
    fun `an unreadable payload throws`() {
        SosPayload.fromJson("{not json")
    }

    @Test
    fun `a satellite payload keeps the account and the compact SOS`() {
        val payload = SatelliteSosPayload("survivor-uid", CompactSos("client-alert-1", 53.5461, -113.4938, "SOS"))

        assertEquals(payload, SatelliteSosPayload.fromJson(payload.toJson()))
    }
}
