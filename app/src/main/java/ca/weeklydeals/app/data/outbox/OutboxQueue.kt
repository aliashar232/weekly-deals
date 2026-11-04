package ca.weeklydeals.app.data.outbox

import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.location.SosOutcome
import ca.weeklydeals.app.data.location.SosQueue
import ca.weeklydeals.app.data.outbox.dao.OutboxDao
import ca.weeklydeals.app.data.outbox.entity.OutboxItem
import ca.weeklydeals.app.data.outbox.entity.OutboxKind
import ca.weeklydeals.app.data.outbox.entity.OutboxStatus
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
 */
class OutboxQueue(
    private val outbox: () -> OutboxDao,
    private val currentUid: () -> String?,
    private val schedule: () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val medicalForAlert: suspend () -> Map<String, String>? = { null },
) : SosQueue {

    override suspend fun queue(clientAlertId: String, reading: LocationReading?): Boolean {
        val uid = currentUid() ?: return false
        put(clientAlertId, OutboxKind.SOS, SosPayload(uid, reading, medicalForAlert()?.toMap()).toJson())
        return true
    }

    override suspend fun awaitOutcome(clientAlertId: String, timeoutMillis: Long): SosOutcome =
        withTimeoutOrNull(timeoutMillis) {
            val settled = outbox().observe(clientAlertId).first { it == null || it.status == OutboxStatus.FAILED }
            if (settled == null) SosOutcome.Delivered else SosOutcome.Refused
        } ?: SosOutcome.Queued

    override suspend fun takeRefused(): Int = takeRefusedIds(OutboxKind.SOS).size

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
        outbox().upsert(OutboxItem(clientId = clientId, kind = kind, payloadJson = payloadJson, nextAttemptAt = clock()))
        schedule()
    }
}
