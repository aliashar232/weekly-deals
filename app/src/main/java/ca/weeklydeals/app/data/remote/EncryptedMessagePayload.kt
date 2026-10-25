package ca.weeklydeals.app.data.remote

import org.json.JSONObject

/** Expiry travels inside the encrypted message, so an old server copy cannot resurrect it. */
data class EncryptedMessagePayload(val body: String, val expiresAt: Long? = null) {
    fun encode(): String {
        require(body.isNotBlank() && (expiresAt == null || expiresAt > 0))
        if (expiresAt == null && !body.startsWith(PREFIX)) return body
        return PREFIX + JSONObject().put("body", body)
            .put("expiresAt", expiresAt ?: JSONObject.NULL).toString()
    }

    companion object {
        private const val PREFIX = "weekly-deals-message-v1:"

        fun decode(plaintext: String): EncryptedMessagePayload {
            if (!plaintext.startsWith(PREFIX)) return EncryptedMessagePayload(plaintext)
            val json = JSONObject(plaintext.removePrefix(PREFIX))
            val body = json.get("body")
            require(body is String && body.isNotBlank() && json.has("expiresAt"))
            val expiry = when (val raw = json.get("expiresAt")) {
                JSONObject.NULL -> null
                is Long -> raw.also { require(it > 0) }
                is Int -> raw.toLong().also { require(it > 0) }
                else -> error("Invalid message expiry")
            }
            return EncryptedMessagePayload(body, expiry)
        }
    }
}
