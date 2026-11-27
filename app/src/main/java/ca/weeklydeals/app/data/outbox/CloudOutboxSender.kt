package ca.weeklydeals.app.data.outbox

import ca.weeklydeals.app.data.outbox.entity.OutboxItem
import ca.weeklydeals.app.data.outbox.entity.OutboxKind
import ca.weeklydeals.app.data.remote.CallableInvoker
import ca.weeklydeals.app.data.remote.CloudFunctions
import ca.weeklydeals.app.data.remote.EncryptedMessageWriter
import ca.weeklydeals.app.data.satellite.SosChannel
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException

/**
 * Delivers outbox items (backlog 22.3, design doc 3.3.5). The item's client ID is the
 * idempotency key, so a retry after a lost response never creates a second alert or message:
 * - SOS calls `sendDistressAlert` with the client ID as `clientAlertId`; the server ignores repeats.
 * - MESSAGE writes the ciphertext with the client ID as its Firestore document ID. Messages are
 *   append-only, so a repeat is refused; when that happens, a message already on the server
 *   from the same account counts as delivered. A disappearing message (#18) carries the same
 *   `expiresAt` on every attempt; one whose time ran out while queued is not sent at all.
 *
 * Network trouble, timeouts and server errors retry with the worker's backoff. A refusal the
 * server will repeat (bad request, no permission, signed out) marks the item FAILED; it is shown
 * after the next unlock. An item queued by another account than the one signed in now is
 * refused rather than sent under the wrong name. [invoker] and [messages] are null without
 * Firebase; items then stay queued. Nothing about an item is logged.
 *
 * SATELLITE_SOS, the compact copy of an SOS queued without a cell network (47.2), goes through
 * [satellite], the simulated satellite channel; it stays queued while that is null.
 */
class CloudOutboxSender(
    private val currentUid: () -> String?,
    private val invoker: () -> CallableInvoker?,
    private val messages: () -> EncryptedMessageWriter?,
    private val timeoutMillis: Long = TIMEOUT_MS,
    private val satellite: () -> SosChannel? = { null },
    private val clock: () -> Long = System::currentTimeMillis,
) : OutboxSender {

    override suspend fun send(item: OutboxItem): SendResult =
        try {
            when (item.kind) {
                OutboxKind.SOS -> sendSos(item)
                OutboxKind.MESSAGE -> sendMessage(item)
                OutboxKind.SATELLITE_SOS -> sendSatellite(item)
                // Document shares and acknowledgements do not use the outbox yet; keep, never drop.
                OutboxKind.DOC_SHARE, OutboxKind.ACK -> SendResult.Retry
            }
        } catch (e: JSONException) {
            // A payload this version cannot read will never become readable.
            SendResult.Rejected
        }

    private suspend fun sendSos(item: OutboxItem): SendResult {
        val payload = SosPayload.fromJson(item.payloadJson)
        accountCheck(payload.senderUid)?.let { return it }
        val callable = invoker() ?: return SendResult.Retry
        val data = mutableMapOf<String, Any?>("clientAlertId" to item.clientId)
        payload.reading?.let {
            data["latitude"] = it.latitude
            data["longitude"] = it.longitude
            data["accuracyMeters"] = it.accuracyMeters
            // Only a cached fix carries its time, so the server marks it last known with its age.
            if (payload.lastKnown) data["recordedAt"] = it.recordedAt
        }
        payload.medicalInfo?.let { data["medicalInfo"] = it }
        if (payload.lowBattery) data["lowBattery"] = true
        return attempt {
            val result = callable.call(CloudFunctions.SEND_DISTRESS_ALERT, data) as? Map<*, *>
            // The alert was already cancelled or resolved: it exists and is closed, so there is
            // nothing to attach the medical details to. Done, not something to retry forever.
            val closed = result?.get("alertStatus").let { it == "cancelled" || it == "resolved" }
            if (payload.medicalInfo != null && !closed && result?.get("medicalAttached") != true) {
                // An older backend may send the SOS while ignoring medical details. Keep the
                // original item for retry rather than falsely confirming the full payload.
                throw IllegalStateException("Medical attachment was not acknowledged")
            }
        }
    }

    private suspend fun sendSatellite(item: OutboxItem): SendResult {
        val payload = SatelliteSosPayload.fromJson(item.payloadJson)
        accountCheck(payload.senderUid)?.let { return it }
        val channel = satellite() ?: return SendResult.Retry
        return channel.send(payload.sos)
    }

    private suspend fun sendMessage(item: OutboxItem): SendResult {
        val payload = MessagePayload.fromJson(item.payloadJson)
        accountCheck(payload.senderUid)?.let { return it }
        // Expired while waiting for a connection: the phones delete it and would discard a late
        // copy, and the rules refuse a past expiry, so there is nothing left to deliver.
        if (payload.expiresAt != null && payload.expiresAt <= clock()) return SendResult.Ok
        val writer = messages() ?: return SendResult.Retry
        val result = attempt {
            writer.write(payload.remoteConversationId, item.clientId, payload.ciphertext, payload.expiresAt)
        }
        if (result != SendResult.Rejected) return result
        // A lost response or an earlier timed-out write may have delivered it already.
        return try {
            when (withTimeoutOrNull(timeoutMillis) { writer.exists(payload.remoteConversationId, item.clientId, payload.senderUid) }) {
                true -> SendResult.Ok
                false -> SendResult.Rejected
                null -> SendResult.Retry
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            classify(e)
        }
    }

    /** Null when [senderUid] is signed in; otherwise the item cannot be sent as queued. */
    private fun accountCheck(senderUid: String): SendResult? =
        if (currentUid() == senderUid) null else SendResult.Rejected

    private suspend fun attempt(block: suspend () -> Unit): SendResult =
        try {
            // Offline, a Firestore write never completes on its own; a timeout counts as a retry.
            if (withTimeoutOrNull(timeoutMillis) { block() } == null) SendResult.Retry else SendResult.Ok
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            classify(e)
        }

    companion object {
        const val TIMEOUT_MS = 15_000L

        // NOT_FOUND is not here: for a callable it means the function is not deployed on this
        // project, which deploying fixes, so an SOS keeps retrying instead of being given up.
        private val PERMANENT_FUNCTIONS = setOf(
            FirebaseFunctionsException.Code.INVALID_ARGUMENT,
            FirebaseFunctionsException.Code.PERMISSION_DENIED,
            FirebaseFunctionsException.Code.UNAUTHENTICATED,
            FirebaseFunctionsException.Code.FAILED_PRECONDITION,
            FirebaseFunctionsException.Code.OUT_OF_RANGE,
        )

        private val PERMANENT_FIRESTORE = setOf(
            FirebaseFirestoreException.Code.INVALID_ARGUMENT,
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            FirebaseFirestoreException.Code.UNAUTHENTICATED,
            FirebaseFirestoreException.Code.NOT_FOUND,
            FirebaseFirestoreException.Code.FAILED_PRECONDITION,
            FirebaseFirestoreException.Code.OUT_OF_RANGE,
        )

        /** Only a refusal the server will repeat is permanent; anything else may pass later. */
        fun classify(error: Exception): SendResult = when (error) {
            is FirebaseFunctionsException -> if (error.code in PERMANENT_FUNCTIONS) SendResult.Rejected else SendResult.Retry
            is FirebaseFirestoreException -> if (error.code in PERMANENT_FIRESTORE) SendResult.Rejected else SendResult.Retry
            else -> SendResult.Retry
        }
    }
}
