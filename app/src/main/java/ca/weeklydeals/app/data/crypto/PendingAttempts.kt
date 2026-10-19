package ca.weeklydeals.app.data.crypto

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * Times of wrong codes typed into the cover search box while the database is locked (design doc
 * 3.3.4, backlog #17). They wait here until the next unlock moves them into `unlock_attempts`.
 * Only the time is kept, never the typed text, and the file is encrypted with the Keystore key
 * [ALIAS], so it shows nothing about failed attempts off the device.
 *
 * Everything is best effort: a missing, corrupt or unreadable file reads as no attempts, and a
 * failed write is dropped. Crashing the cover over this file would reveal the hidden app.
 *
 * `gate_attempts.bin` layout (big-endian):
 * ```
 * "DEALSATT" (8 ASCII bytes) | version u8 = 1 | ivLen u8 | iv | AES-GCM ciphertext+tag
 * ```
 * The plaintext is `count i32 | count x time i64 (UTC epoch ms)`, oldest first, at most [MAX_PENDING].
 */
class PendingAttempts(
    private val file: File,
    private val wrapKeys: WrapKeyProvider,
) {

    /** Queues one failed attempt at [at]; the oldest times are dropped beyond [MAX_PENDING]. */
    @Synchronized
    fun add(at: Long) {
        write((read() + at).takeLast(MAX_PENDING))
    }

    /** The queued times, oldest first. */
    @Synchronized
    fun read(): List<Long> {
        val bytes = try {
            if (!file.isFile) return emptyList()
            file.readBytes()
        } catch (e: IOException) {
            return emptyList()
        }
        return try {
            DataInputStream(bytes.inputStream()).use { input ->
                val magic = ByteArray(MAGIC.size)
                input.readFully(magic)
                if (!magic.contentEquals(MAGIC)) return emptyList()
                if (input.readUnsignedByte() != VERSION) return emptyList()
                val iv = ByteArray(input.readUnsignedByte()).also { input.readFully(it) }
                val ciphertext = ByteArray(input.available()).also { input.readFully(it) }
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, wrapKeys.key(ALIAS), GCMParameterSpec(GCM_TAG_BITS, iv))
                decode(cipher.doFinal(ciphertext))
            }
        } catch (e: IOException) {
            emptyList()
        } catch (e: GeneralSecurityException) {
            emptyList()
        } catch (e: IllegalArgumentException) {
            emptyList()
        } catch (e: IllegalStateException) {
            // The Keystore is unavailable.
            emptyList()
        }
    }

    @Synchronized
    fun clear() {
        file.delete()
    }

    private fun write(times: List<Long>) {
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            // Keystore keys require the cipher to pick the IV.
            cipher.init(Cipher.ENCRYPT_MODE, wrapKeys.key(ALIAS))
            val ciphertext = cipher.doFinal(encode(times))
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.write(MAGIC)
                out.writeByte(VERSION)
                out.writeByte(cipher.iv.size)
                out.write(cipher.iv)
                out.write(ciphertext)
            }
            writeAtomically(file, bytes.toByteArray())
        } catch (e: IOException) {
            // Nothing to log: the cover app must not leave traces of the gate in Logcat.
        } catch (e: GeneralSecurityException) {
            // As above.
        } catch (e: IllegalStateException) {
            // The Keystore is unavailable; as above.
        }
    }

    private fun encode(times: List<Long>): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(times.size)
            times.forEach(out::writeLong)
        }
        return bytes.toByteArray()
    }

    private fun decode(plaintext: ByteArray): List<Long> =
        DataInputStream(plaintext.inputStream()).use { input ->
            val count = input.readInt()
            if (count !in 0..MAX_PENDING || input.available() != count * Long.SIZE_BYTES) return emptyList()
            List(count) { input.readLong() }
        }

    companion object {
        const val FILE_NAME = "gate_attempts.bin"
        const val ALIAS = "deals_attempts"

        /** Matches the 50 attempts the login history shows. */
        const val MAX_PENDING = 50

        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val VERSION = 1
        private val MAGIC = "DEALSATT".toByteArray(Charsets.US_ASCII)
    }
}
