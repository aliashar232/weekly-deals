package ca.weeklydeals.app.data.nearby

import android.util.Log
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.data.local.dao.NearbyPlaceDao
import ca.weeklydeals.app.data.local.entity.NearbyPlaceEntity
import kotlinx.coroutines.CancellationException

/** One search's results, nearest first. */
data class NearbySearch(
    val places: List<NearbyPlace>,
    /** When the search ran, in epoch milliseconds. */
    val fetchedAt: Long,
    /** Which source answered, for the attribution line. */
    val source: String,
)

sealed interface NearbyOutcome {
    /** A source answered; the results are now the cached search. */
    data class Fresh(val search: NearbySearch) : NearbyOutcome

    /** Every source failed (usually no connection); these are the saved results from before. */
    data class Saved(val search: NearbySearch) : NearbyOutcome

    /** Every source failed and nothing is saved. */
    data object Failed : NearbyOutcome
}

/** What the Nearby services screen needs (backlog 48.3 / 48.4). Exists only while unlocked. */
interface NearbyServices {
    /** The last search saved on this phone, or null. */
    suspend fun cached(): NearbySearch?

    suspend fun search(center: SearchCenter): NearbyOutcome
}

/**
 * Tries each [sources] in order (Google Places when a key is configured, then OpenStreetMap) and
 * caches the first answer in the encrypted `nearby_places` table, replacing the previous search.
 * When every source fails it returns the cached search instead. Coordinates are never logged.
 */
class NearbyServicesRepository(
    private val sources: List<NearbyPlacesSource>,
    private val dao: NearbyPlaceDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val radiusMeters: Int = DEFAULT_RADIUS_METERS,
    private val maxPerCategory: Int = MAX_PER_CATEGORY,
) : NearbyServices {

    override suspend fun cached(): NearbySearch? {
        val rows = dao.getAll()
        val first = rows.firstOrNull() ?: return null
        return NearbySearch(rows.map { it.toPlace() }, first.fetchedAt, first.source)
    }

    override suspend fun search(center: SearchCenter): NearbyOutcome {
        for (source in sources) {
            val places = try {
                source.search(center, radiusMeters)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warn("${source.attribution} search failed: ${e.javaClass.simpleName}")
                continue
            }
            val search = NearbySearch(tidy(places, center), clock(), source.attribution)
            try {
                dao.replaceAll(search.toEntities())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The app locked mid-search and closed the database; the results still show.
                warn("caching failed: ${e.javaClass.simpleName}")
            }
            return NearbyOutcome.Fresh(search)
        }
        val saved = try {
            cached()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        return if (saved != null) NearbyOutcome.Saved(saved) else NearbyOutcome.Failed
    }

    /**
     * Nearest first, at most [maxPerCategory] of each kind, without the duplicates OpenStreetMap
     * often has (a hospital mapped both as a point and as its building outline).
     */
    internal fun tidy(places: List<NearbyPlace>, center: SearchCenter): List<NearbyPlace> {
        val kept = mutableListOf<NearbyPlace>()
        places.distinctBy { it.id }.sortedBy { it.distanceFrom(center) }.forEach { place ->
            val duplicate = place.name != null && kept.any {
                it.category == place.category && it.name.equals(place.name, ignoreCase = true) &&
                    distanceMeters(it.latitude, it.longitude, place.latitude, place.longitude) < DUPLICATE_METERS
            }
            if (!duplicate && kept.count { it.category == place.category } < maxPerCategory) kept += place
        }
        return kept
    }

    private fun warn(operation: String) {
        if (BuildConfig.DEBUG) Log.w(TAG, operation)
    }

    companion object {
        /** 8 km reaches a hospital from most of a city without flooding the list. */
        const val DEFAULT_RADIUS_METERS = 8_000
        const val MAX_PER_CATEGORY = 15
        private const val DUPLICATE_METERS = 300.0
        private const val TAG = "NearbyServices"
    }
}

private fun NearbySearch.toEntities() = places.mapIndexed { index, place ->
    NearbyPlaceEntity(
        id = place.id,
        category = place.category,
        name = place.name,
        address = place.address,
        phone = place.phone,
        latitude = place.latitude,
        longitude = place.longitude,
        position = index,
        fetchedAt = fetchedAt,
        source = source,
    )
}

private fun NearbyPlaceEntity.toPlace() = NearbyPlace(
    id = id,
    category = category,
    name = name,
    address = address,
    phone = phone,
    latitude = latitude,
    longitude = longitude,
)
