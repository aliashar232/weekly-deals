package ca.weeklydeals.app.data.location

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Starts an SOS from the secret alert code typed on the cover (backlog 12.2), while the real app
 * stays locked. The saved last location lives in the PIN-protected database, so this takes a
 * fresh fix instead, only if location permission was already granted, and for at most
 * [fixTimeoutMillis]. Without one it falls back to the platform's last known fix if it is at most
 * [maxLastKnownAgeMillis] old, sent with the time it was taken so recipients see its age (design
 * doc 3.1.1: "SOS is sent with the last known location and its age"). With neither, the server
 * uses the last shared position or none. The alert is queued through [sos] (the outbox, 22.3), so
 * it is sent now or as soon as the phone reconnects.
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
    private val maxLastKnownAgeMillis: Long = MAX_LAST_KNOWN_AGE_MS,
) {

    /** Returns true when the alert was queued. Never throws. */
    suspend fun trigger(): Boolean {
        val queue = sos() ?: return false
        val location = location()
        return try {
            queue.queue(newId(), location?.reading, lastKnown = location?.lastKnown ?: false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    private class AlertLocation(val reading: LocationReading, val lastKnown: Boolean)

    private suspend fun location(): AlertLocation? {
        val access = permissions.current()
        if (access == LocationAccess.NONE) return null
        val fresh = safely(fixTimeoutMillis) { source.currentFix(precise = access == LocationAccess.PRECISE) }
        if (fresh != null) {
            return AlertLocation(LocationReading(fresh.latitude, fresh.longitude, fresh.accuracyMeters, clock()), lastKnown = false)
        }
        val cached = safely(LAST_KNOWN_TIMEOUT_MS) { source.lastKnownFix() } ?: return null
        val recordedAt = cached.recordedAt ?: return null
        val age = clock() - recordedAt
        // A fix from the future means the clocks disagree; a small gap is still today's position.
        if (age > maxLastKnownAgeMillis || age < -CLOCK_SKEW_MS) return null
        return AlertLocation(
            LocationReading(cached.latitude, cached.longitude, cached.accuracyMeters, minOf(recordedAt, clock())),
            lastKnown = true,
        )
    }

    private suspend fun safely(timeoutMillis: Long, read: suspend () -> LocationFix?): LocationFix? = try {
        withTimeoutOrNull(timeoutMillis) { read() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    companion object {
        const val FIX_TIMEOUT_MS = 4_000L
        const val MAX_LAST_KNOWN_AGE_MS = 30 * 60_000L
        private const val LAST_KNOWN_TIMEOUT_MS = 2_000L
        private const val CLOCK_SKEW_MS = 2 * 60_000L
    }
}
