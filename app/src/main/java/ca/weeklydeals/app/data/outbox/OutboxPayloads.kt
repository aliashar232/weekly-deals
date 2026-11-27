package ca.weeklydeals.app.data.outbox

import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.satellite.CompactSos
import org.json.JSONObject

/**
 * What a queued SOS needs at delivery time: the account that raised it and the location, if any.
 * The item's client ID is the `clientAlertId`, so it is not repeated here. [lastKnown] marks the
 * reading as the platform's cached fix, sent with its `recordedAt` so recipients see its age.
 */
data class SosPayload(
    val senderUid: String,
    val reading: LocationReading?,
    val medicalInfo: Map<String, String>? = null,
    val lastKnown: Boolean = false,
    /** A low-battery location update from an active check-in, not a full crisis SOS. */
    val lowBattery: Boolean = false,
) {

    fun toJson(): String = JSONObject().apply {
        put(SENDER_UID, senderUid)
        medicalInfo?.let { put("medicalInfo", JSONObject(it)) }
        if (lowBattery) put(LOW_BATTERY, true)
        reading?.let {
            put(LATITUDE, it.latitude)
            put(LONGITUDE, it.longitude)
            put(ACCURACY, it.accuracyMeters)
            put(RECORDED_AT, it.recordedAt)
            if (lastKnown) put(LAST_KNOWN, true)
        }
    }.toString()

    companion object {
        private const val SENDER_UID = "senderUid"
        private const val LATITUDE = "latitude"
        private const val LONGITUDE = "longitude"
        private const val ACCURACY = "accuracyMeters"
        private const val RECORDED_AT = "recordedAt"
        private const val LAST_KNOWN = "lastKnown"
        private const val LOW_BATTERY = "lowBattery"

        /** Throws [org.json.JSONException] for a payload this version cannot read. */
        fun fromJson(json: String): SosPayload {
            val obj = JSONObject(json)
            val reading = if (obj.has(LATITUDE)) {
                LocationReading(
                    latitude = obj.getDouble(LATITUDE),
                    longitude = obj.getDouble(LONGITUDE),
                    accuracyMeters = obj.getDouble(ACCURACY),
                    recordedAt = obj.getLong(RECORDED_AT),
                )
            } else {
                null
            }
            val medical = if (obj.has("medicalInfo")) {
                val fields = obj.getJSONObject("medicalInfo")
                val allowed = setOf("allergies", "conditions", "medications", "notes")
                fields.keys().asSequence().associateWith { key ->
                    val value = fields.get(key)
                    if (key !in allowed || value !is String || value.length > 1000) {
                        throw org.json.JSONException("Invalid medical attachment")
                    }
                    value
                }.takeIf { it.isNotEmpty() }
            } else null
            return SosPayload(obj.getString(SENDER_UID), reading, medical, lastKnown = reading != null && obj.optBoolean(LAST_KNOWN, false), lowBattery = obj.optBoolean(LOW_BATTERY, false))
        }
    }
}

/**
 * A queued compact SOS for the simulated satellite channel (47.2): the account that raised it and
 * the [CompactSos] itself, which already holds the `clientAlertId`.
 */
data class SatelliteSosPayload(val senderUid: String, val sos: CompactSos) {

    fun toJson(): String = JSONObject().apply {
        put(SENDER_UID, senderUid)
        put(SOS, JSONObject(sos.toJson()))
    }.toString()

    companion object {
        private const val SENDER_UID = "senderUid"
        private const val SOS = "sos"

        /** Throws [org.json.JSONException] for a payload this version cannot read. */
        fun fromJson(json: String): SatelliteSosPayload {
            val obj = JSONObject(json)
            return SatelliteSosPayload(obj.getString(SENDER_UID), CompactSos.fromJson(obj.getJSONObject(SOS).toString()))
        }
    }
}

/**
 * A queued chat message. [ciphertext] is already encrypted with the conversation key, so the
 * outbox, which a PIN does not protect, never holds readable message text (design doc 3.3.4).
 * The item's client ID is the message ID and the Firestore document ID.
 * [expiresAt] (epoch millis) is set only for a disappearing message; it is fixed when queued,
 * so every retry writes the same expiry (backlog 18.2).
 */
data class MessagePayload(
    val senderUid: String,
    val remoteConversationId: String,
    val ciphertext: String,
    val expiresAt: Long? = null,
) {

    fun toJson(): String = JSONObject().apply {
        put(SENDER_UID, senderUid)
        put(CONVERSATION, remoteConversationId)
        put(CIPHERTEXT, ciphertext)
        expiresAt?.let { put(EXPIRES_AT, it) }
    }.toString()

    companion object {
        private const val SENDER_UID = "senderUid"
        private const val CONVERSATION = "remoteConversationId"
        private const val CIPHERTEXT = "ciphertext"
        private const val EXPIRES_AT = "expiresAt"

        /** Throws [org.json.JSONException] for a payload this version cannot read. */
        fun fromJson(json: String): MessagePayload {
            val obj = JSONObject(json)
            // Items queued before 18.2 have no expiry field; they are sent as ordinary messages.
            val expiresAt = if (obj.has(EXPIRES_AT)) obj.getLong(EXPIRES_AT) else null
            return MessagePayload(obj.getString(SENDER_UID), obj.getString(CONVERSATION), obj.getString(CIPHERTEXT), expiresAt)
        }
    }
}
