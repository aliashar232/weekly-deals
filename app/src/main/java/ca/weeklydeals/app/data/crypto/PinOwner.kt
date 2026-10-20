package ca.weeklydeals.app.data.crypto

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Remembers which account set this phone's Privacy PIN, so only that account can reset a
 * forgotten PIN (#42). A reset erases the survivor's private data, and Create Account is
 * reachable from the cover: without this check anyone holding the phone could sign in with an
 * account of their own and wipe the survivor's notes and evidence.
 *
 * Only a SHA-256 of the account ID is stored, never an email or other personal data.
 * `gate_owner.bin` layout: `"DEALSOWN" (8 ASCII bytes) | version u8 = 1 | 32-byte digest`.
 * A missing or corrupt file means no owner, which [isOwner] treats as "not this account".
 */
class PinOwner(private val file: File) {

    /** Records [uid] as the owner. Throws if the file cannot be written. */
    fun record(uid: String) {
        writeAtomically(file, MAGIC + byteArrayOf(VERSION.toByte()) + digest(uid))
    }

    /** True only when [uid] is the recorded owner. */
    fun isOwner(uid: String): Boolean {
        val bytes = try {
            if (!file.isFile) return false
            file.readBytes()
        } catch (e: IOException) {
            return false
        }
        if (bytes.size != MAGIC.size + 1 + DIGEST_BYTES) return false
        if (!bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) return false
        if (bytes[MAGIC.size].toInt() != VERSION) return false
        return MessageDigest.isEqual(bytes.copyOfRange(MAGIC.size + 1, bytes.size), digest(uid))
    }

    private fun digest(uid: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest((DOMAIN + uid).toByteArray(Charsets.UTF_8))

    companion object {
        const val FILE_NAME = "gate_owner.bin"

        private const val VERSION = 1
        private const val DIGEST_BYTES = 32
        private const val DOMAIN = "ca.weeklydeals.pin-owner:"
        private val MAGIC = "DEALSOWN".toByteArray(Charsets.US_ASCII)
    }
}
