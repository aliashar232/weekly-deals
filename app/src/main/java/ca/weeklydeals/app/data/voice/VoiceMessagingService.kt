package ca.weeklydeals.app.data.voice

import android.util.AtomicFile
import ca.weeklydeals.app.data.local.entity.MessageEntity
import ca.weeklydeals.app.data.outbox.OutboxQueue
import ca.weeklydeals.app.data.remote.FirebaseMessageDataSource
import ca.weeklydeals.app.data.repository.MessageRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** Captured recipient and local vault: switching chats must never reroute a voice note. */
data class VoiceChatContext(val localId: String, val remoteId: String, val repository: MessageRepository,
    val source: FirebaseMessageDataSource, val outbox: OutboxQueue, val expiresAt: Long?)

class VoiceMessagingService(private val storage: FirebaseStorage, private val auth: FirebaseAuth, private val pendingDir: File) {
    suspend fun send(chat: VoiceChatContext, bytes: ByteArray, durationMs: Long) {
        val ownedAudio = bytes.copyOf()
        try { withContext(Dispatchers.IO) {
        val uid = auth.currentUser?.uid ?: error("Sign in to send a voice note.")
        check(chat.repository.canSend(chat.localId)) { "This conversation is read-only." }
        val (envelope, packet) = VoiceCrypto.seal(ownedAudio, chat.remoteId, uid, "voice-${UUID.randomUUID()}", durationMs)
        val file = pendingFile(envelope.id)
        var saved: MessageEntity? = null
        try {
            val atomic = AtomicFile(file)
            val output = atomic.startWrite()
            try { output.write(packet); atomic.finishWrite(output) } catch (e: Exception) { atomic.failWrite(output); throw e }
            saved = chat.repository.sendWithId(chat.localId, envelope.encode(), envelope.id, chat.expiresAt)
                ?: error("This conversation is read-only.")
            chat.repository.markUploading(saved.id)
            uploadAndQueue(chat, saved)
        } catch (e: TimeoutCancellationException) {
            if (saved == null) file.delete() else chat.repository.markFailed(saved.id)
            throw java.io.IOException("Voice transfer timed out.", e)
        } catch (e: CancellationException) {
            if (saved == null) file.delete()
            throw e
        } catch (e: Exception) {
            if (saved == null) file.delete() else chat.repository.markFailed(saved.id)
            throw e
        } finally { packet.fill(0) }
        } } finally { ownedAudio.fill(0) }
    }

    suspend fun retry(chat: VoiceChatContext, messageId: String) = withContext(Dispatchers.IO) {
        val message = chat.repository.getMessage(messageId) ?: error("Message is no longer available.")
        check(message.outgoing && message.conversationId == chat.localId && chat.repository.canSend(chat.localId))
        try { chat.repository.markUploading(message.id); uploadAndQueue(chat, message) }
        catch (e: TimeoutCancellationException) { chat.repository.markFailed(message.id); throw java.io.IOException("Voice transfer timed out.", e) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { chat.repository.markFailed(message.id); throw e }
    }

    private suspend fun uploadAndQueue(chat: VoiceChatContext, message: MessageEntity) {
        val envelope = VoiceEnvelope.parse(message.body) ?: error("Invalid voice note.")
        check(envelope.conversation == chat.remoteId && envelope.sender == auth.currentUser?.uid) { "Voice note belongs to another account or conversation." }
        check(message.expiresAt == null || message.expiresAt > System.currentTimeMillis()) { "Voice note has expired." }
        val ref = storage.reference.child(envelope.path)
        val packet = try { withTimeout(20_000) { ref.getBytes(VoiceEnvelope.MAX_BYTES.toLong()).await() } }
        catch (e: StorageException) {
            if (e.errorCode != StorageException.ERROR_OBJECT_NOT_FOUND) throw e
            null
        }
        if (packet != null) {
            try { check(packet.size == envelope.size && VoiceCrypto.checksum(packet) == envelope.checksum) }
            finally { packet.fill(0) }
        } else {
            val bytes = pendingFile(envelope.id).readBytes()
            try {
                check(bytes.size == envelope.size && VoiceCrypto.checksum(bytes) == envelope.checksum)
                val upload = ref.putBytes(bytes, StorageMetadata.Builder().setContentType("application/octet-stream").build())
                try { withTimeout(30_000) { upload.await() } }
                catch (e: CancellationException) { upload.cancel(); throw e }
            } finally { bytes.fill(0) }
        }
        check(chat.repository.canSend(chat.localId) && auth.currentUser?.uid == envelope.sender)
        val encrypted = chat.source.encrypt(chat.remoteId, message)
        check(chat.outbox.queueMessage(message.id, chat.remoteId, encrypted, message.expiresAt)) { "Message could not be queued." }
        chat.repository.markPending(message.id)
        pendingFile(envelope.id).delete()
    }

    suspend fun load(envelope: VoiceEnvelope): ByteArray = withContext(Dispatchers.IO) {
        envelope.validate()
        val local = File(pendingDir, "${envelope.id}.bin")
        val packet = if (local.isFile && envelope.sender == auth.currentUser?.uid) {
            check(local.length() == envelope.size.toLong())
            local.readBytes()
        } else try { withTimeout(20_000) { storage.reference.child(envelope.path).getBytes(VoiceEnvelope.MAX_BYTES.toLong()).await() } }
            catch (e: TimeoutCancellationException) { throw java.io.IOException("Voice download timed out.", e) }
        try { VoiceCrypto.open(envelope, packet) } finally { packet.fill(0) }
    }

    private fun pendingFile(id: String): File {
        check(id.matches(Regex("[A-Za-z0-9_-]{8,80}")))
        check(pendingDir.isDirectory || pendingDir.mkdirs())
        return File(pendingDir, "$id.bin")
    }
}
