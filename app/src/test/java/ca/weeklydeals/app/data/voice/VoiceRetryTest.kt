package ca.weeklydeals.app.data.voice

import ca.weeklydeals.app.data.local.entity.MessageEntity
import ca.weeklydeals.app.data.local.entity.DeliveryStatus
import ca.weeklydeals.app.data.outbox.OutboxQueue
import ca.weeklydeals.app.data.remote.FirebaseMessageDataSource
import ca.weeklydeals.app.data.repository.MessageRepository
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageReference
import io.mockk.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [36])
class VoiceRetryTest {
    @Test fun retryUsesTheOriginalEncryptedAttachmentAndNeverClaimsServerDelivery() = runBlocking {
        val storage = mockk<FirebaseStorage>(); val root = mockk<StorageReference>(); val ref = mockk<StorageReference>()
        val auth = mockk<FirebaseAuth>(); val user = mockk<FirebaseUser>()
        every { auth.currentUser } returns user; every { user.uid } returns "sender"
        val repository = mockk<MessageRepository>(relaxed = true)
        val source = mockk<FirebaseMessageDataSource>(); val queue = mockk<OutboxQueue>()
        val (envelope, packet) = VoiceCrypto.seal(byteArrayOf(1,2,3), "conversation", "sender", "voice-12345", 1000)
        val message = MessageEntity("message-1", "local-1", true, envelope.encode(), 1, DeliveryStatus.FAILED)
        every { storage.reference } returns root; every { root.child(envelope.path) } returns ref
        every { ref.getBytes(VoiceEnvelope.MAX_BYTES.toLong()) } answers { Tasks.forResult(packet.copyOf()) }
        coEvery { repository.getMessage("message-1") } returns message
        coEvery { repository.canSend("local-1") } returns true
        coEvery { source.encrypt("conversation", message) } returns "opaque-conversation-ciphertext"
        coEvery { queue.queueMessage("message-1", "conversation", "opaque-conversation-ciphertext") } returns true
        val chat = VoiceChatContext("local-1", "conversation", repository, source, queue, null)
        VoiceMessagingService(storage, auth, File(System.getProperty("java.io.tmpdir"), "unused-voice-test")).retry(chat, "message-1")
        coVerify(exactly = 1) { repository.markPending("message-1") }
        coVerify(exactly = 0) { repository.markSent(any()) }
        coVerify(exactly = 0) { repository.sendWithId(any(), any(), any(), any(), any()) }
        coVerify(exactly = 1) { queue.queueMessage("message-1", "conversation", "opaque-conversation-ciphertext") }
        verify(exactly = 0) { ref.putBytes(any<ByteArray>(), any()) }
    }

    @Test fun failedUploadKeepsOnlyCiphertextAndNeverQueuesOrMarksDelivered() = runBlocking {
        val storage = mockk<FirebaseStorage>(); val root = mockk<StorageReference>(); val ref = mockk<StorageReference>()
        val auth = mockk<FirebaseAuth>(); val user = mockk<FirebaseUser>()
        every { auth.currentUser } returns user; every { user.uid } returns "sender"
        every { storage.reference } returns root; every { root.child(any()) } returns ref
        every { ref.getBytes(any()) } returns Tasks.forException(java.io.IOException("offline"))
        val repository = mockk<MessageRepository>(relaxed = true)
        val source = mockk<FirebaseMessageDataSource>(); val queue = mockk<OutboxQueue>()
        coEvery { repository.canSend("local-1") } returns true
        var savedBody = ""
        coEvery { repository.sendWithId("local-1", any(), any(), any(), any()) } coAnswers {
            savedBody = secondArg()
            MessageEntity("message-1", "local-1", true, savedBody, 1)
        }
        val directory = java.nio.file.Files.createTempDirectory("voice-failure-test-").toFile()
        val plain = "fake private audio".toByteArray()
        try {
            val chat = VoiceChatContext("local-1", "conversation", repository, source, queue, null)
            try { VoiceMessagingService(storage, auth, directory).send(chat, plain, 1000); fail("Must report failure") }
            catch (_: java.io.IOException) { }
            val envelope = checkNotNull(VoiceEnvelope.parse(savedBody))
            val stored = directory.resolve("${envelope.id}.bin").readBytes()
            assertFalse(stored.toString(Charsets.ISO_8859_1).contains("fake private audio"))
            assertArrayEquals(plain, VoiceCrypto.open(envelope, stored))
            coVerify { repository.markFailed("message-1") }
            coVerify(exactly = 0) { repository.markSent(any()) }
            coVerify(exactly = 0) { queue.queueMessage(any(), any(), any()) }
        } finally { plain.fill(0); directory.deleteRecursively() }
    }
}
