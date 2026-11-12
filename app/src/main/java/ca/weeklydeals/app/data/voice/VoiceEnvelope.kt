package ca.weeklydeals.app.data.voice

import org.json.JSONObject
import java.util.Base64

/** This descriptor, including the random file key, travels INSIDE the existing encrypted message. */
data class VoiceEnvelope(val id: String, val conversation: String, val sender: String, val key: String,
    val checksum: String, val size: Int, val durationMs: Long) {
    val path get() = "voiceNotes/$conversation/$sender/$id"
    fun encode(): String = PREFIX + JSONObject().put("id", id).put("conversation", conversation)
        .put("sender", sender).put("key", key).put("checksum", checksum).put("size", size).put("durationMs", durationMs).toString()
    fun validate() {
        require(id.matches(Regex("[A-Za-z0-9_-]{8,80}")))
        require(conversation.isNotBlank() && '/' !in conversation && sender.isNotBlank() && '/' !in sender)
        require(Base64.getDecoder().decode(key).size == 32 && checksum.matches(Regex("[a-f0-9]{64}")))
        require(size in 29..MAX_BYTES && durationMs in 1..MAX_DURATION_MS)
    }
    companion object {
        const val PREFIX = "weekly-deals-voice-v1:"
        const val MAX_BYTES = 2 * 1024 * 1024
        const val MAX_DURATION_MS = 120_000L
        fun parse(body: String): VoiceEnvelope? {
            if (!body.startsWith(PREFIX)) return null
            return try {
                val json = JSONObject(body.removePrefix(PREFIX))
                VoiceEnvelope(json.getString("id"), json.getString("conversation"), json.getString("sender"),
                    json.getString("key"), json.getString("checksum"), json.getInt("size"), json.getLong("durationMs")).also { it.validate() }
            } catch (_: Exception) { null }
        }
    }
}
