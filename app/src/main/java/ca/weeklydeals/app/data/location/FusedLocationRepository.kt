package ca.weeklydeals.app.data.location

import android.util.Log
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.data.local.dao.LastLocationDao
import ca.weeklydeals.app.data.local.entity.LastLocationEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeout

/**
 * [LocationRepository] over a [LocationSource] (the Fused Location Provider in the app) and the
 * encrypted `last_location` table (backlog 3.2 / 3.3). Coordinates are never logged.
 */
class FusedLocationRepository(
    private val source: LocationSource,
    private val dao: LastLocationDao,
    private val permissions: LocationPermissions,
    private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
    private val clock: () -> Long = System::currentTimeMillis,
) : LocationRepository {

    override suspend fun refresh(): LocationResult {
        val access = permissions.current()
        if (access == LocationAccess.NONE) return LocationResult.PermissionMissing

        val fix = try {
            withTimeout(timeoutMillis) { source.currentFix(precise = access == LocationAccess.PRECISE) }
        } catch (e: TimeoutCancellationException) {
            warn("refresh timed out")
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            // Permission revoked between the check and the request.
            warn("refresh lost permission")
            return LocationResult.PermissionMissing
        } catch (e: Exception) {
            warn("refresh failed: ${e.javaClass.simpleName}")
            null
        } ?: return LocationResult.Unavailable

        val reading = LocationReading(
            latitude = fix.latitude,
            longitude = fix.longitude,
            accuracyMeters = fix.accuracyMeters,
            recordedAt = clock(),
        )
        dao.upsert(reading.toEntity())
        return LocationResult.Success(reading)
    }

    override suspend fun lastKnown(): LocationReading? = dao.get()?.toReading()

    override fun observeLastKnown(): Flow<LocationReading?> = dao.observe().map { it?.toReading() }

    private fun warn(operation: String) {
        if (BuildConfig.DEBUG) Log.w(TAG, operation)
    }

    companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 15_000L
        private const val TAG = "LocationRepository"
    }
}

internal fun LocationReading.toEntity() = LastLocationEntity(
    latitude = latitude,
    longitude = longitude,
    accuracyMeters = accuracyMeters,
    recordedAt = recordedAt,
)

internal fun LastLocationEntity.toReading() = LocationReading(
    latitude = latitude,
    longitude = longitude,
    accuracyMeters = accuracyMeters,
    recordedAt = recordedAt,
)
