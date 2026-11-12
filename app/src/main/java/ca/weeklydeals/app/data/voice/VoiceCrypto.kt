package ca.weeklydeals.app.data.voice

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object VoiceCrypto {
    fun checksum(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    fun seal(bytes: ByteArray, conversation: String, sender: String, id: String, durationMs: Long): Pair<VoiceEnvelope, ByteArray> {
        require(bytes.isNotEmpty() && bytes.size <= VoiceEnvelope.MAX_BYTES - 28)
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD("voice:$conversation:$id".toByteArray())
            val packet = nonce + cipher.doFinal(bytes)
            val envelope = VoiceEnvelope(id, conversation, sender, Base64.getEncoder().encodeToString(key), checksum(packet), packet.size, durationMs)
            envelope.validate()
            return envelope to packet
        } finally { key.fill(0); nonce.fill(0) }
    }
    fun open(envelope: VoiceEnvelope, packet: ByteArray): ByteArray {
        envelope.validate()
        require(packet.size == envelope.size && checksum(packet) == envelope.checksum) { "Voice file integrity check failed." }
        val key = Base64.getDecoder().decode(envelope.key)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, packet.copyOfRange(0, 12)))
            cipher.updateAAD("voice:${envelope.conversation}:${envelope.id}".toByteArray())
            return cipher.doFinal(packet, 12, packet.size - 12)
        } finally { key.fill(0) }
    }
}
