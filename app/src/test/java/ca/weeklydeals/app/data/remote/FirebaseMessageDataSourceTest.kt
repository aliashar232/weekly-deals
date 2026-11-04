package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.local.entity.MessageEntity
import ca.weeklydeals.app.data.repository.MessageRepository
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.*
import io.mockk.*
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ca.weeklydeals.app.data.remote.dto.MessageDto
import com.google.firebase.Timestamp
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FirebaseMessageDataSourceTest {
    private val firestore = mockk<FirebaseFirestore>()
    private val auth = mockk<FirebaseAuth>()
    private val cipher = mockk<ConversationMessageCipher>()
    private val conversations = mockk<CollectionReference>()
    private val conversation = mockk<DocumentReference>()
    private val messages = mockk<CollectionReference>()

    private fun source(): FirebaseMessageDataSource {
        val user = mockk<FirebaseUser>()
        every { auth.currentUser } returns user
        every { user.uid } returns "sender-uid"
        every { firestore.collection("conversations") } returns conversations
        every { conversations.document("chosen-conversation") } returns conversation
        every { conversation.collection("messages") } returns messages
        return FirebaseMessageDataSource(firestore, auth, cipher)
    }

    @Test fun sendEncryptsAndWritesOnlyToTheChosenConversationAndPropagatesRejection() = runTest {
        val source = source()
        val document = mockk<DocumentReference>()
        val payload = slot<Map<String, Any>>()
        every { messages.document("message-id") } returns document
        every { document.set(capture(payload)) } returns Tasks.forException(IllegalStateException("Rejected"))
        coEvery { cipher.encrypt("chosen-conversation", "Private text") } returns "encrypted-body"
        val ciphertext = source.encrypt("chosen-conversation", MessageEntity("message-id", "chosen-conversation", true, "Private text", 1000))
        try {
            source.write("chosen-conversation", "message-id", ciphertext)
            fail("Server rejection must propagate")
        } catch (_: IllegalStateException) { }
        assertEquals("encrypted-body", payload.captured["body"])
        assertEquals("sender-uid", payload.captured["senderUid"])
        assertFalse(payload.captured.values.contains("Private text"))
        verify(exactly = 1) { conversations.document("chosen-conversation") }
    }

    @Test fun existsOnlyCountsTheSameSendersMessageOnTheServer() = runTest {
        val source = source()
        val document = mockk<DocumentReference>()
        val snapshot = mockk<DocumentSnapshot>()
        every { messages.document("message-id") } returns document
        every { document.get(Source.SERVER) } returns Tasks.forResult(snapshot)
        every { snapshot.exists() } returns true
        every { snapshot.getString("senderUid") } returns "sender-uid"

        assertTrue(source.exists("chosen-conversation", "message-id", "sender-uid"))
        assertFalse(source.exists("chosen-conversation", "message-id", "other-uid"))
    }

    @Test fun pendingLocalSnapshotsNeverMarkAnOutgoingMessageAsServerConfirmed() = runTest {
        val source = source()
        val query = mockk<Query>()
        val callback = slot<EventListener<QuerySnapshot>>()
        val snapshot = mockk<QuerySnapshot>()
        val change = mockk<DocumentChange>()
        val document = mockk<QueryDocumentSnapshot>()
        val metadata = mockk<SnapshotMetadata>()
        val repository = mockk<MessageRepository>()
        every { messages.orderBy("sentAt", Query.Direction.ASCENDING) } returns query
        every { query.addSnapshotListener(capture(callback)) } returns mockk()
        every { snapshot.documentChanges } returns listOf(change)
        every { change.document } returns document
        every { document.metadata } returns metadata
        every { metadata.hasPendingWrites() } returns true
        source.listen("chosen-conversation", "chosen-conversation", repository, this) { fail("Unexpected listener error") }
        callback.captured.onEvent(snapshot, null)
        coVerify(exactly = 0) { cipher.decrypt(any(), any()) }
        coVerify(exactly = 0) { repository.receiveRemote(any(), any(), any(), any(), any()) }
    }

    @Test fun expiryIsEncryptedWithTheMessageAndOnlyItsTimestampIsWrittenForTheServer() = runTest {
        val source = source()
        val plaintext = slot<String>()
        coEvery { cipher.encrypt("chosen-conversation", capture(plaintext)) } returns "encrypted-expiring-body"
        val document = mockk<DocumentReference>()
        val payload = slot<Map<String, Any>>()
        every { messages.document("message-id") } returns document
        every { document.set(capture(payload)) } returns Tasks.forResult(null)

        val ciphertext = source.encrypt("chosen-conversation", MessageEntity(
            "message-id", "chosen-conversation", true, "Private text", 1_000L, expiresAt = 5_000L,
        ))
        source.write("chosen-conversation", "message-id", ciphertext, expiresAt = 5_000L)

        assertEquals(EncryptedMessagePayload("Private text", 5_000L), EncryptedMessagePayload.decode(plaintext.captured))
        assertEquals(setOf("senderUid", "body", "sentAt", "expiresAt"), payload.captured.keys)
        assertEquals("encrypted-expiring-body", payload.captured["body"])
        assertEquals(Timestamp(Date(5_000L)), payload.captured["expiresAt"])
    }

    @Test fun aMessageWithoutATimerHasNoServerExpiry() = runTest {
        val source = source()
        val document = mockk<DocumentReference>()
        val payload = slot<Map<String, Any>>()
        every { messages.document("message-id") } returns document
        every { document.set(capture(payload)) } returns Tasks.forResult(null)

        source.write("chosen-conversation", "message-id", "encrypted-body")

        assertEquals(setOf("senderUid", "body", "sentAt"), payload.captured.keys)
    }

    @Test fun listenerPassesDecryptedExpiryToTheRepositoryOnEveryReplay() {
        val repository = mockk<MessageRepository>()
        val received = mutableListOf<Pair<String, Long?>>()
        val failures = mutableListOf<Throwable>()
        runTest {
            val source = source()
            val query = mockk<Query>()
            val callback = slot<EventListener<QuerySnapshot>>()
            val snapshot = mockk<QuerySnapshot>()
            val change = mockk<DocumentChange>()
            val document = mockk<QueryDocumentSnapshot>()
            val metadata = mockk<SnapshotMetadata>()
            every { messages.orderBy("sentAt", Query.Direction.ASCENDING) } returns query
            every { query.addSnapshotListener(capture(callback)) } returns mockk()
            every { snapshot.documentChanges } returns listOf(change)
            every { change.document } returns document
            every { document.metadata } returns metadata
            every { metadata.hasPendingWrites() } returns false
            every { document.id } returns "expiring-message"
            every { document.toObject(MessageDto::class.java) } returns MessageDto(senderUid = "other-uid", body = "ciphertext")
            every { document.getTimestamp("sentAt") } returns Timestamp(Date(1_000L))
            coEvery { cipher.decrypt("chosen-conversation", "ciphertext") } returns EncryptedMessagePayload("Gone later", 5_000L).encode()
            coEvery { repository.receiveRemote(any(), any(), any(), any(), any(), any()) } coAnswers {
                received += thirdArg<String>() to arg<Long?>(5)
                true
            }
            source.listen("chosen-conversation", "local-conversation", repository, this, failures::add)
            callback.captured.onEvent(snapshot, null)
            callback.captured.onEvent(snapshot, null)
        }
        assertEquals(listOf("Gone later" to 5_000L, "Gone later" to 5_000L), received)
        assertTrue(failures.isEmpty())
    }
}
