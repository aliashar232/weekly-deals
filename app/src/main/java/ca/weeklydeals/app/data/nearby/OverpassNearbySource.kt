package ca.weeklydeals.app.data.nearby

import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/**
 * Hospitals, police and safe places (fire stations, pharmacies, 24/7 shops) from OpenStreetMap through the
 * public Overpass API (backlog 48.3). Needs no key, so it is the default source and the fallback
 * when Google Places fails. Data © OpenStreetMap contributors (ODbL); the screen credits it.
 *
 * The search point is rounded to about 100 m before it leaves the phone ([OverpassQuery]).
 */
class OverpassNearbySource(
    private val transport: HttpTransport,
    private val endpoint: String = DEFAULT_ENDPOINT,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : NearbyPlacesSource {

    override val attribution: String = "OpenStreetMap"

    override suspend fun search(center: SearchCenter, radiusMeters: Int): List<NearbyPlace> {
        val query = OverpassQuery.build(center, radiusMeters)
        val body = withContext(io) {
            transport.post(endpoint, OverpassQuery.formBody(query), OverpassQuery.HEADERS)
        }
        return OverpassParser.parse(body)
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://overpass-api.de/api/interpreter"
    }
}

/** Builds the Overpass QL request. Pure, so it is unit tested as text. */
object OverpassQuery {
    /** Overpass answers with at most this many elements; the repository keeps the nearest. */
    const val MAX_ELEMENTS = 120

    /** 24/7 amenities that are not somewhere a person can wait (machines, parking, benches). */
    const val UNSUITABLE_AMENITIES =
        "^(atm|vending_machine|parking|parking_space|bicycle_parking|charging_station|toilets|bench|waste_basket)$"

    val HEADERS: Map<String, String> = mapOf(
        "Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8",
        "Accept" to "application/json",
    )

    fun build(center: SearchCenter, radiusMeters: Int): String {
        val around = "(around:$radiusMeters,${coarse(center.latitude)},${coarse(center.longitude)})"
        return "[out:json][timeout:25];(" +
            "nwr[\"amenity\"=\"hospital\"]$around;" +
            "nwr[\"amenity\"=\"police\"]$around;" +
            "nwr[\"amenity\"=\"fire_station\"]$around;" +
            "nwr[\"amenity\"=\"pharmacy\"]$around;" +
            "nwr[\"shop\"][\"opening_hours\"=\"24/7\"]$around;" +
            "nwr[\"amenity\"][\"amenity\"!~\"$UNSUITABLE_AMENITIES\"][\"opening_hours\"=\"24/7\"]$around;" +
            ");out center $MAX_ELEMENTS;"
    }

    fun formBody(query: String): String = "data=" + URLEncoder.encode(query, "UTF-8")

    /** Three decimals is about 110 m: enough to find the nearest services, not a street address. */
    fun coarse(value: Double): String = String.format(Locale.US, "%.3f", value)
}

/** Reads an Overpass `[out:json]` answer into [NearbyPlace]s. */
object OverpassParser {
    /** Throws [IOException] for anything that isn't an Overpass JSON answer. */
    fun parse(body: String): List<NearbyPlace> {
        val elements = try {
            JSONObject(body).getJSONArray("elements")
        } catch (e: JSONException) {
            throw IOException("not an Overpass answer", e)
        }
        return (0 until elements.length()).mapNotNull { index ->
            elements.optJSONObject(index)?.let(::place)
        }
    }

    private fun place(element: JSONObject): NearbyPlace? {
        val tags = element.optJSONObject("tags") ?: return null
        val category = categoryOf(tags) ?: return null
        // Nodes carry lat/lon; ways and relations carry a "center" because of `out center`.
        val point = if (element.has("lat")) element else element.optJSONObject("center") ?: return null
        val latitude = point.optDouble("lat")
        val longitude = point.optDouble("lon")
        if (latitude.isNaN() || longitude.isNaN() || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
        val type = element.optString("type").ifEmpty { "node" }
        val id = element.optLong("id", -1L).takeIf { it >= 0 } ?: return null
        return NearbyPlace(
            id = "osm:$type/$id",
            category = category,
            name = tags.text("name") ?: tags.text("official_name"),
            address = address(tags),
            phone = (tags.text("phone") ?: tags.text("contact:phone"))?.firstOfList(),
            latitude = latitude,
            longitude = longitude,
        )
    }

    /** Hospital and police win; fire stations, pharmacies and 24/7 shops or amenities are safe places. */
    internal fun categoryOf(tags: JSONObject): NearbyCategory? {
        val amenity = tags.optString("amenity")
        return when {
            amenity == "hospital" -> NearbyCategory.HOSPITAL
            amenity == "police" -> NearbyCategory.POLICE
            amenity == "fire_station" || amenity == "pharmacy" -> NearbyCategory.SAFE_PLACE
            tags.optString("opening_hours").trim() != "24/7" -> null
            tags.optString("shop").isNotEmpty() -> NearbyCategory.SAFE_PLACE
            amenity.isNotEmpty() && !Regex(OverpassQuery.UNSUITABLE_AMENITIES).matches(amenity) -> NearbyCategory.SAFE_PLACE
            else -> null
        }
    }

    /** "10240 Kingsway NW, Edmonton", or `addr:full`, or null. */
    private fun address(tags: JSONObject): String? {
        tags.text("addr:full")?.let { return it }
        val street = listOfNotNull(tags.text("addr:housenumber"), tags.text("addr:street")).joinToString(" ")
        return listOf(street, tags.text("addr:city").orEmpty()).filter { it.isNotBlank() }
            .joinToString(", ").ifBlank { null }
    }

    private fun JSONObject.text(key: String): String? = optString(key).trim().ifEmpty { null }

    /** OSM separates several numbers with ";"; the first is the main line. */
    private fun String.firstOfList(): String? = split(';').first().trim().ifEmpty { null }
}
