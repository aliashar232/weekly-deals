package ca.weeklydeals.app.data.outbox

import ca.weeklydeals.app.data.checkin.CheckInCoordinator
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.location.SosOutcome
import ca.weeklydeals.app.data.location.SosQueue
import ca.weeklydeals.app.data.outbox.dao.OutboxDao
import ca.weeklydeals.app.data.outbox.entity.OutboxItem
import ca.weeklydeals.app.data.outbox.entity.OutboxKind
import ca.weeklydeals.app.data.outbox.entity.OutboxStatus
import ca.weeklydeals.app.data.satellite.CompactSos
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Puts SOS alerts and chat messages into the outbox and starts the drain (backlog 22.3,
 * design doc 3.3.5). Each item's client ID is its idempotency key on the server: the
 * `clientAlertId` of an alert, the Firestore document ID of a message.
 *
 * [currentUid] is the signed-in account; it is stored with the item so a later sign-in with
 * another account never sends it under that account's name. [schedule] is
 * `OutboxScheduler.enqueue`. Nothing about an item is logged.
 *
 * [needsSatellite] says whether the phone has no cell network right now (47.2). If so, an SOS
 * also queues a compact copy for the simulated satellite channel under the same `clientAlertId`;
 * the server merges both into one alert. [satelliteMessage] is the survivor's chosen short message
 * for that copy (47.3), read only when a copy is queued.
 */
class OutboxQueue(
    private val outbox: () -> OutboxDao,
    private val currentUid: () -> String?,
    private val schedule: () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val medicalForAlert: suspend () -> Map<String, String>? = { null },
    private val needsSatellite: () -> Boolean = { false },
    private val satelliteMessage: suspend () -> String? = { null },
) : SosQueue {

    /** Alerts that also went to the simulated satellite channel in this process, for the screen. */
    private val satelliteAlerts = ConcurrentHashMap.newKeySet<String>()

    override suspend fun queue(clientAlertId: String, reading: LocationReading?): Boolean =
        queue(clientAlertId, reading, lastKnown = false)

    override suspend fun queue(clientAlertId: String, reading: LocationReading?, lastKnown: Boolean): Boolean {
        val uid = currentUid() ?: return false
        return queueForOwner(clientAlertId, reading, uid, lastKnown)
    }

    /** A persisted check-in must never be sent under a different account after sign-in changes. */
    suspend fun queueForOwner(clientAlertId: String, reading: LocationReading?, uid: String, lastKnown: Boolean = false): Boolean {
        if (CheckInCoordinator.isLowBatteryAlertId(clientAlertId)) return queueLowBattery(clientAlertId, reading, uid)
        if (currentUid() != uid) return false
        val medical = medicalForAlert()?.toMap()
        if (currentUid() != uid) return false
        val located = lastKnown && reading != null
        upsert(clientAlertId, OutboxKind.SOS, SosPayload(uid, reading, medical, lastKnown = located).toJson())
        queueSatelliteCopy(uid, clientAlertId, reading, located)
        schedule()
        return true
    }

    /** The low-battery update: marked in the payload, the fix shows its age, and no satellite copy (not a crisis SOS). */
    private suspend fun queueLowBattery(clientAlertId: String, reading: LocationReading?, uid: String): Boolean {
        if (currentUid() != uid) return false
        upsert(clientAlertId, OutboxKind.SOS, SosPayload(uid, reading, null, lastKnown = reading != null, lowBattery = true).toJson())
        schedule()
        return true
    }

    override suspend fun viaSatellite(clientAlertId: String): Boolean = clientAlertId in satelliteAlerts

    /**
     * The compact copy for the simulated satellite channel, only without a cell network. It never
     * stops the full SOS, which is already queued: any failure here just skips the copy.
     */
    private suspend fun queueSatelliteCopy(uid: String, clientAlertId: String, reading: LocationReading?, lastKnown: Boolean) {
        try {
            if (!needsSatellite()) return
            val payload = SatelliteSosPayload(uid, CompactSos.from(clientAlertId, reading, satelliteMessageOrDefault(), lastKnown))
            upsert(satelliteClientId(clientAlertId), OutboxKind.SATELLITE_SOS, payload.toJson())
            satelliteAlerts += clientAlertId
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The full SOS still goes out over any connection.
        }
    }

    /** The chosen message, or the default when none is saved or it can't be read or sent. */
    private suspend fun satelliteMessageOrDefault(): String =
        try {
            satelliteMessage()?.takeIf(CompactSos::isValidMessage) ?: CompactSos.DEFAULT_MESSAGE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CompactSos.DEFAULT_MESSAGE
        }

    override suspend fun awaitOutcome(clientAlertId: String, timeoutMillis: Long): SosOutcome =
        withTimeoutOrNull(timeoutMillis) {
            val settled = outbox().observe(clientAlertId).first { it == null || it.status == OutboxStatus.FAILED }
            if (settled == null) SosOutcome.Delivered else SosOutcome.Refused
        } ?: SosOutcome.Queued

    /** A refused satellite copy is dropped silently: its full SOS is the one reported. */
    override suspend fun takeRefused(): Int =
        takeRefusedIds(OutboxKind.SOS).size.also { outbox().deleteFailed(OutboxKind.SATELLITE_SOS.name) }

    /**
     * Queues a message whose [ciphertext] is already encrypted for [remoteConversationId].
     * A disappearing message passes its [expiresAt] so the server copy is deleted too (18.2).
     * Returns false, queuing nothing, while signed out.
     */
    suspend fun queueMessage(
        messageId: String,
        remoteConversationId: String,
        ciphertext: String,
        expiresAt: Long? = null,
    ): Boolean {
        val uid = currentUid() ?: return false
        put(messageId, OutboxKind.MESSAGE, MessagePayload(uid, remoteConversationId, ciphertext, expiresAt).toJson())
        return true
    }

    /**
     * Client IDs of [kind] items the server refused for good, which are then removed from the
     * outbox: the caller shows them after unlock (design doc 3.3.4), messages as "Not sent".
     */
    suspend fun takeRefusedIds(kind: OutboxKind): List<String> {
        val dao = outbox()
        return dao.failed(kind.name).map { item ->
            dao.delete(item.clientId)
            item.clientId
        }
    }

    private suspend fun put(clientId: String, kind: OutboxKind, payloadJson: String) {
        upsert(clientId, kind, payloadJson)
        schedule()
    }

    private suspend fun upsert(clientId: String, kind: OutboxKind, payloadJson: String) {
        outbox().upsert(OutboxItem(clientId = clientId, kind = kind, payloadJson = payloadJson, nextAttemptAt = clock()))
    }

    companion object {
        /** The outbox key of an alert's satellite copy; the alert's own key is its clientAlertId. */
        fun satelliteClientId(clientAlertId: String): String = "satellite-$clientAlertId"
    }
}
