package ca.weeklydeals.app.data.nearby

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The kinds of place the Nearby services map shows (backlog 48.3, #122). Stored by name in the
 * encrypted cache, so new entries need no migration.
 */
enum class NearbyCategory { HOSPITAL, POLICE, SAFE_PLACE }

/**
 * One hospital or police station near the survivor (backlog #48). Public directory data, but
 * where it was searched from says where the survivor is, so it is only cached in the encrypted
 * database and never logged.
 */
data class NearbyPlace(
    /** Stable per source, e.g. `osm:node/123` or `places:ChIJ...`. */
    val id: String,
    val category: NearbyCategory,
    /** Null when the map data has no name; the screen then shows the category instead. */
    val name: String?,
    val address: String?,
    val phone: String?,
    val latitude: Double,
    val longitude: Double,
)

/** Where a search was made from. Never logged. */
data class SearchCenter(val latitude: Double, val longitude: Double)

/** Great-circle distance in metres between two points (haversine; plenty for a few kilometres). */
fun distanceMeters(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): Double {
    val dLat = Math.toRadians(toLat - fromLat)
    val dLng = Math.toRadians(toLng - fromLng)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(fromLat)) * cos(Math.toRadians(toLat)) * sin(dLng / 2).pow(2)
    return 2 * EARTH_RADIUS_METERS * asin(sqrt(a.coerceIn(0.0, 1.0)))
}

fun NearbyPlace.distanceFrom(center: SearchCenter): Double =
    distanceMeters(center.latitude, center.longitude, latitude, longitude)

private const val EARTH_RADIUS_METERS = 6_371_000.0
