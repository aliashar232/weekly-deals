package ca.weeklydeals.app.data.crypto

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * The secret emergency alert code (backlog 12.1): `#` and six digits that, typed into the cover
 * search bar, start an SOS without opening the real app (12.2). It must be checked while the app
 * is locked, so it cannot live in the PIN-protected database.
 *
 * Never stored in plain text: [file] holds a random salt and SHA-256(salt + code), and that pair
 * is AES-GCM encrypted under the device-bound Keystore key [ALIAS]. As with the PIN's outer wrap
 * (design doc 3.3.4), a copy of the file is worthless off the phone, so its one million possible
 * codes cannot be tried elsewhere.
 *
 * Everything is best effort on the reading side: a missing, corrupt or unreadable file means no
 * code is set, and [matches] never throws. Crashing the cover would reveal the hidden app.
 *
 * `alert_code.bin` layout: `"DEALSALC" (8 ASCII bytes) | version u8 = 1 | ivLen u8 | iv |
 * AES-GCM ciphertext+tag`, whose plaintext is a [SALT_BYTES]-byte salt and the 32-byte digest.
 */
class AlertCode(
    private val file: File,
    private val wrapKeys: WrapKeyProvider,
) {
    private val random = SecureRandom()

    /** True when a code has been saved. */
    fun isSet(): Boolean = file.isFile

    /** Saves [code] (six digits, without the `#`). Throws if the Keystore or storage fails. */
    fun set(code: String) {
        require(PasscodeGate.CODE.matches("#$code")) { "An alert code is six digits" }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val secret = salt + digest(salt, code)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, wrapKeys.key(ALIAS))
            val ciphertext = cipher.doFinal(secret)
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.write(MAGIC)
                out.writeByte(VERSION)
                out.writeByte(cipher.iv.size)
                out.write(cipher.iv)
                out.write(ciphertext)
            }
            writeAtomically(file, bytes.toByteArray())
        } finally {
            Arrays.fill(secret, 0)
        }
    }

    /** Turns the alert code off. */
    fun clear() {
        file.delete()
    }

    /** True only when [code] (six digits, without the `#`) is the saved alert code. */
    fun matches(code: String): Boolean {
        val secret = read() ?: return false
        return try {
            val salt = secret.copyOfRange(0, SALT_BYTES)
            MessageDigest.isEqual(secret.copyOfRange(SALT_BYTES, secret.size), digest(salt, code))
        } finally {
            Arrays.fill(secret, 0)
        }
    }

    private fun read(): ByteArray? {
        val bytes = try {
            if (!file.isFile) return null
            file.readBytes()
        } catch (e: IOException) {
            return null
        }
        return try {
            DataInputStream(bytes.inputStream()).use { input ->
                val magic = ByteArray(MAGIC.size)
                input.readFully(magic)
                if (!magic.contentEquals(MAGIC)) return null
                if (input.readUnsignedByte() != VERSION) return null
                val iv = ByteArray(input.readUnsignedByte()).also { input.readFully(it) }
                val ciphertext = ByteArray(input.available()).also { input.readFully(it) }
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, wrapKeys.key(ALIAS), GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.doFinal(ciphertext).takeIf { it.size == SALT_BYTES + DIGEST_BYTES }
            }
        } catch (e: IOException) {
            null
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: RuntimeException) {
            // A bad IV in a corrupt file, or a Keystore provider failure.
            null
        }
    }

    private fun digest(salt: ByteArray, code: String): ByteArray =
        MessageDigest.getInstance("SHA-256").run {
            update(salt)
            digest(code.toByteArray(Charsets.US_ASCII))
        }

    companion object {
        const val FILE_NAME = "alert_code.bin"
        const val ALIAS = "deals_alert_code"

        private const val SALT_BYTES = 16
        private const val DIGEST_BYTES = 32
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val VERSION = 1
        private val MAGIC = "DEALSALC".toByteArray(Charsets.US_ASCII)
    }
}

/** The emergency alert code as Settings sees it (backlog 12.1); `AppContainer` implements it. */
interface AlertCodeSettings {
    suspend fun isSet(): Boolean

    /** Saves [code]; false, saving nothing, when it is the Privacy PIN. */
    suspend fun set(code: String): Boolean

    suspend fun clear()

    /** True when [pin] is the alert code, which Change and Reset PIN must refuse. */
    suspend fun isAlertCode(pin: String): Boolean
}
