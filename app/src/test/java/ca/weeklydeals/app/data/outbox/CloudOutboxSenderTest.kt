package ca.weeklydeals.app.data.outbox

import ca.weeklydeals.app.data.auth.firestoreError
import ca.weeklydeals.app.data.auth.functionsError
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.outbox.entity.OutboxItem
import ca.weeklydeals.app.data.outbox.entity.OutboxKind
import ca.weeklydeals.app.data.remote.CallableInvoker
import ca.weeklydeals.app.data.remote.CloudFunctions
import ca.weeklydeals.app.data.remote.EncryptedMessageWriter
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException
import java.io.IOException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CloudOutboxSenderTest {

    private val reading = LocationReading(53.5461, -113.4938, 12.0, 1_000L)
    private val calls = mutableListOf<Pair<String, Map<String, Any?>?>>()
    private var callError: Exception? = null
    private var callResult: Any? = null
    private val invoker = CallableInvoker { name, data ->
        calls += name to data
        callError?.let { throw it }
        callResult
    }
    private val writer = FakeWriter()
    private var uid: String? = UID

    private val sender = CloudOutboxSender({ uid }, { invoker }, { writer })

    private fun sos(reading: LocationReading? = this.reading, sender: String = UID) =
        OutboxItem(ALERT_ID, OutboxKind.SOS, SosPayload(sender, reading).toJson(), nextAttemptAt = 0L)

    private fun message(sender: String = UID, expiresAt: Long? = null) =
        OutboxItem(MESSAGE_ID, OutboxKind.MESSAGE, MessagePayload(sender, CONVERSATION, CIPHERTEXT, expiresAt).toJson(), nextAttemptAt = 0L)

    @Test fun medicalSnapshotRequiresBackendAcknowledgmentAndNeverChangesOnRetry() = runTest {
        val medical = mapOf("allergies" to "Test allergy")
        val item = OutboxItem(ALERT_ID, OutboxKind.SOS, SosPayload(UID, null, medical).toJson(), nextAttemptAt = 0L)
        assertEquals(SendResult.Retry, sender.send(item))
        assertEquals(medical, calls.last().second!!["medicalInfo"])
        callResult = mapOf("medicalAttached" to true)
        assertEquals(SendResult.Ok, sender.send(item))
        assertEquals(calls.first().second, calls.last().second)
        uid = "other-account"
        assertEquals(SendResult.Rejected, sender.send(item))
    }

    // SOS

    @Test
    fun `an SOS calls sendDistressAlert with the client id and the fix`() = runTest {
        assertEquals(SendResult.Ok, sender.send(sos()))

        assertEquals(
            listOf(
                CloudFunctions.SEND_DISTRESS_ALERT to mapOf(
                    "clientAlertId" to ALERT_ID,
                    "latitude" to 53.5461,
                    "longitude" to -113.4938,
                    "accuracyMeters" to 12.0,
                ),
            ),
            calls,
        )
    }

    @Test
    fun `an SOS without a fix sends only the client id`() = runTest {
        assertEquals(SendResult.Ok, sender.send(sos(reading = null)))

        assertEquals(mapOf("clientAlertId" to ALERT_ID), calls.single().second)
    }

    @Test
    fun `network trouble, server errors and an undeployed function retry`() = runTest {
        listOf(
            IOException("offline"),
            functionsError(FirebaseFunctionsException.Code.UNAVAILABLE),
            functionsError(FirebaseFunctionsException.Code.INTERNAL),
            functionsError(FirebaseFunctionsException.Code.NOT_FOUND),
        ).forEach { error ->
            callError = error
            assertEquals(error.toString(), SendResult.Retry, sender.send(sos()))
        }
    }

    @Test
    fun `a refusal the server will repeat marks the SOS failed`() = runTest {
        listOf(
            FirebaseFunctionsException.Code.PERMISSION_DENIED,
            FirebaseFunctionsException.Code.UNAUTHENTICATED,
            FirebaseFunctionsException.Code.INVALID_ARGUMENT,
        ).forEach { code ->
            callError = functionsError(code)
            assertEquals(code.name, SendResult.Rejected, sender.send(sos()))
        }
    }

    @Test
    fun `an SOS queued by another account is refused and never sent`() = runTest {
        assertEquals(SendResult.Rejected, sender.send(sos(sender = "other-uid")))
        uid = null
        assertEquals(SendResult.Rejected, sender.send(sos()))

        assertTrue(calls.isEmpty())
    }

    @Test
    fun `without Firebase the SOS stays queued`() = runTest {
        val offline = CloudOutboxSender({ UID }, { null }, { null })

        assertEquals(SendResult.Retry, offline.send(sos()))
        assertEquals(SendResult.Retry, offline.send(message()))
    }

    @Test
    fun `a call that never answers times out into a retry`() = runTest {
        val slow = CloudOutboxSender({ UID }, { CallableInvoker { _, _ -> awaitCancellation() } }, { writer }, timeoutMillis = 1_000L)

        assertEquals(SendResult.Retry, slow.send(sos()))
    }

    // MESSAGE

    @Test
    fun `a message is written with its client id as the document id`() = runTest {
        assertEquals(SendResult.Ok, sender.send(message()))

        assertEquals(listOf(Triple(CONVERSATION, MESSAGE_ID, CIPHERTEXT)), writer.writes)
        assertEquals(listOf<Long?>(null), writer.expiries)
    }

    @Test
    fun `a disappearing message is written with the same expiry on every attempt`() = runTest {
        val timed = CloudOutboxSender({ UID }, { invoker }, { writer }, clock = { NOW })
        writer.writeError = firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE)
        assertEquals(SendResult.Retry, timed.send(message(expiresAt = NOW + 60_000L)))

        writer.writeError = null
        assertEquals(SendResult.Ok, timed.send(message(expiresAt = NOW + 60_000L)))

        assertEquals(listOf<Long?>(NOW + 60_000L, NOW + 60_000L), writer.expiries)
    }

    @Test
    fun `a disappearing message that expired while queued is dropped without a write`() = runTest {
        val timed = CloudOutboxSender({ UID }, { invoker }, { writer }, clock = { NOW })

        assertEquals(SendResult.Ok, timed.send(message(expiresAt = NOW)))
        assertTrue(writer.writes.isEmpty())
    }

    @Test
    fun `a refused repeat of a message already on the server counts as delivered`() = runTest {
        writer.writeError = firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED)
        writer.existing = true

        assertEquals(SendResult.Ok, sender.send(message()))
    }

    @Test
    fun `a refused message that is not on the server is marked failed`() = runTest {
        writer.writeError = firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED)

        assertEquals(SendResult.Rejected, sender.send(message()))
    }

    @Test
    fun `a refused message whose check fails offline is retried`() = runTest {
        writer.writeError = firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED)
        writer.existsError = firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE)

        assertEquals(SendResult.Retry, sender.send(message()))
    }

    @Test
    fun `an unavailable server or an offline write retries the message`() = runTest {
        writer.writeError = firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE)
        assertEquals(SendResult.Retry, sender.send(message()))

        writer.writeError = null
        writer.hang = true
        val slow = CloudOutboxSender({ UID }, { invoker }, { writer }, timeoutMillis = 1_000L)
        assertEquals(SendResult.Retry, slow.send(message()))
    }

    @Test
    fun `a message queued by another account is refused and never written`() = runTest {
        assertEquals(SendResult.Rejected, sender.send(message(sender = "other-uid")))

        assertTrue(writer.writes.isEmpty())
    }

    // Other cases

    @Test
    fun `an unreadable payload is refused`() = runTest {
        val broken = OutboxItem(ALERT_ID, OutboxKind.SOS, "{not json", nextAttemptAt = 0L)

        assertEquals(SendResult.Rejected, sender.send(broken))
    }

    @Test
    fun `kinds that do not use the outbox yet are kept`() = runTest {
        val share = OutboxItem("share-1", OutboxKind.DOC_SHARE, "{}", nextAttemptAt = 0L)

        assertEquals(SendResult.Retry, sender.send(share))
    }

    private class FakeWriter : EncryptedMessageWriter {
        val writes = mutableListOf<Triple<String, String, String>>()
        /** The expiry of every attempt, including refused ones. */
        val expiries = mutableListOf<Long?>()
        var writeError: Exception? = null
        var existsError: Exception? = null
        var existing = false
        var hang = false

        override suspend fun write(remoteConversationId: String, messageId: String, ciphertext: String, expiresAt: Long?) {
            if (hang) awaitCancellation()
            expiries += expiresAt
            writeError?.let { throw it }
            writes += Triple(remoteConversationId, messageId, ciphertext)
        }

        override suspend fun exists(remoteConversationId: String, messageId: String, senderUid: String): Boolean {
            existsError?.let { throw it }
            return existing
        }
    }

    private companion object {
        const val UID = "survivor-uid"
        const val ALERT_ID = "0b6f2c1e-7d4a-4f3e-9c2b-5a8e1d0f3b7c"
        const val MESSAGE_ID = "5d2a9e4b-1c3f-4a7d-8e6b-0f9c2d1a3e5b"
        const val CONVERSATION = "conversation-1"
        const val CIPHERTEXT = "Q2lwaGVydGV4dCBvbmx5LCBuZXZlciByZWFkYWJsZSB0ZXh0"
        const val NOW = 1_800_000_000_000L
    }
}
