package ca.weeklydeals.app.data.voice

import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoiceCryptoTest {
    @Test fun attachmentRoundTripsWithoutPlaintextAndDescriptorSurvivesEncryptedMessageEncoding() {
        val plain = "private fake audio".toByteArray()
        val (envelope, packet) = VoiceCrypto.seal(plain, "conversation-1", "sender", "voice-12345", 1000)
        assertFalse(packet.toString(Charsets.ISO_8859_1).contains("private fake audio"))
        val encoded = ca.weeklydeals.app.data.remote.EncryptedMessagePayload(envelope.encode(), 99999).encode()
        val decoded = ca.weeklydeals.app.data.remote.EncryptedMessagePayload.decode(encoded)
        assertEquals(99999L, decoded.expiresAt)
        assertEquals(envelope, VoiceEnvelope.parse(decoded.body))
        assertArrayEquals(plain, VoiceCrypto.open(envelope, packet))
    }
    @Test fun tamperingWrongKeyAndCrossConversationReuseAreRejected() {
        val (envelope, packet) = VoiceCrypto.seal(byteArrayOf(1,2,3,4), "conversation-1", "sender", "voice-12345", 1000)
        fun rejects(block: () -> Unit) { try { block(); fail("Must reject invalid audio") } catch (_: Exception) {} }
        val tampered = packet.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
        rejects { VoiceCrypto.open(envelope, tampered) }
        rejects { VoiceCrypto.open(envelope.copy(conversation = "other-conversation"), packet) }
        val other = VoiceCrypto.seal(byteArrayOf(5), "conversation-1", "sender", "voice-12345", 1000).first
        rejects { VoiceCrypto.open(envelope.copy(key = other.key), packet) }
    }
    @Test fun invalidDurationsAndUnsafeDescriptorsCannotEnterThePlayer() {
        for (duration in listOf(0L, 120001L)) {
            try { VoiceCrypto.seal(byteArrayOf(1), "conversation", "sender", "voice-12345", duration); fail("Invalid duration") }
            catch (_: IllegalArgumentException) {}
        }
        val envelope = VoiceCrypto.seal(byteArrayOf(1), "conversation", "sender", "voice-12345", 1).first
        assertNull(VoiceEnvelope.parse(envelope.copy(id = "../escape").encode()))
        assertNull(VoiceEnvelope.parse(VoiceEnvelope.PREFIX + "not json"))
    }
}
