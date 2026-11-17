package ca.weeklydeals.app.data.satellite

import ca.weeklydeals.app.data.location.LocationReading
import java.text.Normalizer
import kotlin.math.roundToLong
import org.json.JSONException
import org.json.JSONObject

/**
 * The compact SOS the satellite channel carries (47.2): the alert id, the position rounded to
 * 5 decimals (about 1 m) and a short [message]. The message is the one the survivor chose in
 * Settings ahead of time (47.3, design doc 3.2.5.a.i), or [DEFAULT_MESSAGE]. Keep it small:
 * a real satellite message allows only a few hundred bytes, so the encoded form stays within
 * [MAX_WIRE_BYTES]. No medical details or accuracy ever go in here.
 *
 * Field names match the `relaySatelliteSos` callable: `clientAlertId`, `lat`, `lng`, `msg`, and
 * `at` (epoch seconds) only when the position is the phone's last known fix rather than a fresh one.
 * [clientAlertId] is the same id as the full SOS, so both make one alert on the server.
 */
data class CompactSos(
    val clientAlertId: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val message: String? = DEFAULT_MESSAGE,
    /** When a last known (cached) position was taken, in epoch seconds; null for a fresh fix. */
    val recordedAtSeconds: Long? = null,
) {
    init {
        require(CLIENT_ALERT_ID.matches(clientAlertId)) { "Invalid alert id" }
        require((latitude == null) == (longitude == null)) { "Latitude and longitude go together" }
        require(latitude == null || latitude in -90.0..90.0) { "Latitude out of range" }
        require(longitude == null || longitude in -180.0..180.0) { "Longitude out of range" }
        require(message == null || isValidMessage(message)) { "Message must be 1 to $MAX_MESSAGE_CHARS plain characters" }
        require(recordedAtSeconds == null || (latitude != null && recordedAtSeconds > 0)) { "A position time needs a position" }
    }

    /** The callable's arguments; absent fields are left out rather than sent as null. */
    fun toCallableData(): Map<String, Any> = buildMap {
        put(ID, clientAlertId)
        latitude?.let { put(LAT, it) }
        longitude?.let { put(LNG, it) }
        message?.let { put(MSG, it) }
        recordedAtSeconds?.let { put(AT, it) }
    }

    fun toJson(): String = JSONObject(toCallableData()).toString()

    /** Size of [toJson] in bytes; always at most [MAX_WIRE_BYTES]. */
    val wireBytes: Int get() = toJson().toByteArray(Charsets.UTF_8).size

    companion object {
        /** Sent until the survivor chooses a message (47.3); the first preset in Settings. */
        const val DEFAULT_MESSAGE = "SOS - I need help."
        const val MAX_MESSAGE_CHARS = 100
        const val MAX_WIRE_BYTES = 256

        private const val ID = "clientAlertId"
        private const val LAT = "lat"
        private const val LNG = "lng"
        private const val MSG = "msg"
        private const val AT = "at"

        /** Same rule as the server: letters, digits, spaces and a little punctuation, no quotes. */
        private val MESSAGE = Regex("^[A-Za-z0-9 .,!?'():-]{1,$MAX_MESSAGE_CHARS}$")
        private val CLIENT_ALERT_ID = Regex("^[A-Za-z0-9_-]{8,64}$")
        private val ACCENTS = Regex("\\p{Mn}+")

        /** True when [message] fits the compact SOS, by the same rule as the server. */
        fun isValidMessage(message: String): Boolean = MESSAGE.matches(message)

        /**
         * What the survivor typed, made to fit where it safely can: spaces trimmed and collapsed,
         * accents dropped ("é" to "e") and curly apostrophes made straight. It may still be invalid,
         * for example with quotes or emoji, so check [isValidMessage] afterwards.
         */
        fun normaliseMessage(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "")
                .replace('’', '\'').replace('‘', '\'')
                .trim().replace(Regex("\\s+"), " ")

        /**
         * The compact form of an SOS with [clientAlertId] and the fix [reading], if any. A [lastKnown]
         * reading also carries the second it was taken.
         */
        fun from(clientAlertId: String, reading: LocationReading?, message: String? = DEFAULT_MESSAGE, lastKnown: Boolean = false) =
            CompactSos(
                clientAlertId, reading?.latitude?.let(::round), reading?.longitude?.let(::round), message,
                recordedAtSeconds = reading?.takeIf { lastKnown }?.let { it.recordedAt / 1000 },
            )

        /** Rounds to 5 decimals, about a metre, which is all the compact SOS carries. */
        fun round(coordinate: Double): Double = (coordinate * 100_000).roundToLong() / 100_000.0

        /** Throws [JSONException] for a payload this version cannot read. */
        fun fromJson(json: String): CompactSos {
            val obj = JSONObject(json)
            return try {
                CompactSos(
                    clientAlertId = obj.getString(ID),
                    latitude = if (obj.has(LAT)) obj.getDouble(LAT) else null,
                    longitude = if (obj.has(LNG)) obj.getDouble(LNG) else null,
                    message = if (obj.has(MSG)) obj.getString(MSG) else null,
                    recordedAtSeconds = if (obj.has(AT)) obj.getLong(AT) else null,
                )
            } catch (e: IllegalArgumentException) {
                throw JSONException("Invalid compact SOS")
            }
        }
    }
}
