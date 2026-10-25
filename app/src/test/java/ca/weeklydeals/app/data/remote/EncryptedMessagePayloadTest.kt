package ca.weeklydeals.app.data.remote

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EncryptedMessagePayloadTest {
    @Test fun legacyMessagesRemainReadable() {
        assertEquals(EncryptedMessagePayload("Hello"), EncryptedMessagePayload.decode("Hello"))
    }

    @Test fun expiryAndUnicodeSurviveEncryptedPayloadRoundTrip() {
        val payload = EncryptedMessagePayload("Hello \"friend\" — café", 2_000_000L)
        assertEquals(payload, EncryptedMessagePayload.decode(payload.encode()))
    }

    @Test fun malformedVersionedPayloadIsRejected() {
        assertThrows(Exception::class.java) { EncryptedMessagePayload.decode("weekly-deals-message-v1:{}") }
    }

    @Test fun reservedPrefixCanStillBeSentAsOrdinaryText() {
        val payload = EncryptedMessagePayload("weekly-deals-message-v1:hello")
        assertEquals(payload, EncryptedMessagePayload.decode(payload.encode()))
    }

    @Test fun coercibleButInvalidTypesAreRejected() {
        listOf("{\"body\":5,\"expiresAt\":123}",
            "{\"body\":\"hello\",\"expiresAt\":1.5}",
            "{\"body\":\"hello\",\"expiresAt\":\"123\"}").forEach {
            assertThrows(Exception::class.java) { EncryptedMessagePayload.decode("weekly-deals-message-v1:$it") }
        }
    }
}
