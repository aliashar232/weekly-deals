package ca.weeklydeals.app.data.nearby

import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Google Places API (New) Nearby Search (backlog 48.3), used only when `places.apiKey` is set in
 * the ignored local.properties (see docs/saad/48.1-cloud-safeguards.md). One request covers both
 * types, so a search costs one call against the daily quota.
 *
 * A key restricted to Android apps only works over REST when the request names the app, so
 * [androidHeaders] carries `X-Android-Package` and `X-Android-Cert` ([PlacesRequest.androidHeaders]).
 */
class PlacesNearbySource(
    private val apiKey: String,
    private val transport: HttpTransport,
    private val androidHeaders: Map<String, String> = emptyMap(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : NearbyPlacesSource {

    override val attribution: String = "Google"

    override suspend fun search(center: SearchCenter, radiusMeters: Int): List<NearbyPlace> {
        val body = withContext(io) {
            transport.post(PlacesRequest.URL, PlacesRequest.body(center, radiusMeters), PlacesRequest.headers(apiKey) + androidHeaders)
        }
        return PlacesParser.parse(body)
    }
}

/** Builds the Nearby Search (New) request. Pure, so it is unit tested without a key. */
object PlacesRequest {
    const val URL = "https://places.googleapis.com/v1/places:searchNearby"

    /** The API's maximum for one Nearby Search. */
    const val MAX_RESULTS = 20

    /**
     * Only the fields the screen shows. The field mask sets the price tier: the phone number
     * puts the call in the "Enterprise" SKU, which the 48.1 quota and budget alert account for.
     */
    const val FIELD_MASK = "places.id,places.displayName,places.formattedAddress,places.location," +
        "places.nationalPhoneNumber,places.primaryType,places.types"

    fun headers(apiKey: String): Map<String, String> = mapOf(
        "Content-Type" to "application/json; charset=UTF-8",
        "X-Goog-Api-Key" to apiKey,
        "X-Goog-FieldMask" to FIELD_MASK,
    )

    /** Required for a key restricted to this Android app; [certSha1] is the signing certificate's SHA-1. */
    fun androidHeaders(packageName: String, certSha1: ByteArray?): Map<String, String> = buildMap {
        put("X-Android-Package", packageName)
        if (certSha1 != null) put("X-Android-Cert", certSha1.joinToString("") { "%02X".format(it) })
    }

    fun body(center: SearchCenter, radiusMeters: Int): String = JSONObject()
        .put("includedTypes", JSONArray(listOf("hospital", "police")))
        .put("maxResultCount", MAX_RESULTS)
        .put("rankPreference", "DISTANCE")
        .put(
            "locationRestriction",
            JSONObject().put(
                "circle",
                JSONObject()
                    .put(
                        "center",
                        JSONObject()
                            // Rounded to about 100 m, like the Overpass query.
                            .put("latitude", OverpassQuery.coarse(center.latitude).toDouble())
                            .put("longitude", OverpassQuery.coarse(center.longitude).toDouble()),
                    )
                    .put("radius", radiusMeters.toDouble()),
            ),
        )
        .toString()
}

/** Reads a Nearby Search (New) answer into [NearbyPlace]s. */
object PlacesParser {
    fun parse(body: String): List<NearbyPlace> {
        val root = try {
            JSONObject(body)
        } catch (e: JSONException) {
            throw IOException("not a Places answer", e)
        }
        // No matches comes back as an empty object.
        val places = root.optJSONArray("places") ?: return emptyList()
        return (0 until places.length()).mapNotNull { places.optJSONObject(it)?.let(::place) }
    }

    private fun place(json: JSONObject): NearbyPlace? {
        val id = json.optString("id").ifEmpty { return null }
        val types = buildList {
            json.optString("primaryType").takeIf { it.isNotEmpty() }?.let(::add)
            json.optJSONArray("types")?.let { array -> for (i in 0 until array.length()) add(array.optString(i)) }
        }
        val category = types.firstNotNullOfOrNull {
            when (it) {
                "police" -> NearbyCategory.POLICE
                "hospital" -> NearbyCategory.HOSPITAL
                else -> null
            }
        } ?: return null
        val location = json.optJSONObject("location") ?: return null
        val latitude = location.optDouble("latitude")
        val longitude = location.optDouble("longitude")
        if (latitude.isNaN() || longitude.isNaN()) return null
        return NearbyPlace(
            id = "places:$id",
            category = category,
            name = json.optJSONObject("displayName")?.optString("text")?.trim()?.ifEmpty { null },
            address = json.optString("formattedAddress").trim().ifEmpty { null },
            phone = json.optString("nationalPhoneNumber").trim().ifEmpty { null },
            latitude = latitude,
            longitude = longitude,
        )
    }
}
