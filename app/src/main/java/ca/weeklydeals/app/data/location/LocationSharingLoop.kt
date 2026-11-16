package ca.weeklydeals.app.data.location

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Why background sharing stopped by itself. */
enum class SharingStop {
    /** The location permission was taken away. */
    PermissionMissing,

    /** Nobody is chosen any more. */
    NobodyChosen,
}

/**
 * Background live location sharing (57.3): every [intervalMillis] reads one fix and shares it with
 * the audience saved at that moment, so a change on the sharing screen applies to the next update.
 * A missed fix or a failed upload (offline) is skipped and tried again next time; nothing is kept.
 * Runs until cancelled, or returns why it had to stop. Coordinates are never logged.
 */
class LocationSharingLoop(
    private val source: LocationSource,
    private val permissions: LocationPermissions,
    private val publisher: LiveLocationPublisher,
    private val audience: suspend () -> LocationAudience,
    private val clock: () -> Long = System::currentTimeMillis,
    private val intervalMillis: Long = INTERVAL_MS,
    private val fixTimeoutMillis: Long = FIX_TIMEOUT_MS,
) {
    suspend fun run(): SharingStop {
        while (true) {
            val access = permissions.current()
            if (access == LocationAccess.NONE) return SharingStop.PermissionMissing
            val chosen = bestEffort { audience() } ?: LocationAudience()
            if (chosen.isEmpty) return SharingStop.NobodyChosen
            val fix = try {
                withTimeoutOrNull(fixTimeoutMillis) { source.currentFix(precise = access == LocationAccess.PRECISE) }
            } catch (e: SecurityException) {
                return SharingStop.PermissionMissing
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (fix != null) {
                val reading = LocationReading(fix.latitude, fix.longitude, fix.accuracyMeters, clock())
                bestEffort { publisher.publish(reading, chosen) }
            }
            delay(intervalMillis)
        }
    }

    private suspend fun <T> bestEffort(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    companion object {
        /** One update a minute keeps "updated … ago" fresh for viewers without draining the battery. */
        const val INTERVAL_MS = 60_000L
        const val FIX_TIMEOUT_MS = 30_000L
    }
}
