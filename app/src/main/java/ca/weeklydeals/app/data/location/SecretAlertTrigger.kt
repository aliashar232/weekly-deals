package ca.weeklydeals.app.data.location

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Starts an SOS from the secret alert code typed on the cover (backlog 12.2), while the real app
 * stays locked. The saved last location lives in the PIN-protected database, so this takes a
 * fresh fix instead, only if location permission was already granted, and for at most
 * [fixTimeoutMillis]; without one the alert goes out without a location. The alert is queued
 * through [sos] (the outbox, 22.3), so it is sent now or as soon as the phone reconnects.
 *
 * Nothing is shown and nothing is logged: the cover must look exactly as after a wrong code.
 */
class SecretAlertTrigger(
    private val sos: () -> SosQueue?,
    private val source: LocationSource,
    private val permissions: LocationPermissions,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val fixTimeoutMillis: Long = FIX_TIMEOUT_MS,
) {

    /** Returns true when the alert was queued. Never throws. */
    suspend fun trigger(): Boolean {
        val queue = sos() ?: return false
        val reading = currentReading()
        return try {
            queue.queue(newId(), reading)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun currentReading(): LocationReading? {
        val access = permissions.current()
        if (access == LocationAccess.NONE) return null
        val fix = try {
            withTimeoutOrNull(fixTimeoutMillis) { source.currentFix(precise = access == LocationAccess.PRECISE) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        return fix?.let { LocationReading(it.latitude, it.longitude, it.accuracyMeters, clock()) }
    }

    companion object {
        const val FIX_TIMEOUT_MS = 4_000L
    }
}
