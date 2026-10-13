package ca.weeklydeals.app.data.location

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The device's position for the survivor (backlog 3.2 / 3.3). Only exists while the app is
 * unlocked, because the last known fix is stored in the encrypted database.
 */
interface LocationRepository {
    /**
     * Reads the current location once through the Fused Location Provider and stores it as the
     * last known fix. Returns [LocationResult.PermissionMissing] without touching the provider
     * when location permission has not been granted.
     */
    suspend fun refresh(): LocationResult

    /** The last fix saved on this device, or null if none has been taken yet. */
    suspend fun lastKnown(): LocationReading?

    fun observeLastKnown(): Flow<LocationReading?>
}

sealed interface LocationResult {
    data class Success(val reading: LocationReading) : LocationResult

    data object PermissionMissing : LocationResult

    /** Location is off or the provider returned no fix; the cached fix (if any) is unchanged. */
    data object Unavailable : LocationResult
}

/** Used until the location client is wired in, and in previews. */
object UnavailableLocationRepository : LocationRepository {
    override suspend fun refresh(): LocationResult = LocationResult.Unavailable

    override suspend fun lastKnown(): LocationReading? = null

    override fun observeLastKnown(): Flow<LocationReading?> = flowOf(null)
}
