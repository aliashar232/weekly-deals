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
}
