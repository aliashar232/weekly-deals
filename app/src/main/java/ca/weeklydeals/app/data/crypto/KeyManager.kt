package ca.weeklydeals.app.data.crypto

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Creates and recovers the SQLCipher database key with the two-wrap scheme of design doc 3.3.4.
 *
 * - Inner wrap: AES-256-GCM under a key derived from the PIN with PBKDF2-HMAC-SHA256
 *   ([PBKDF2_ITERATIONS] rounds, random [SALT_BYTES]-byte salt).
 * - Outer wrap: AES-256-GCM under the device-bound key [WRAP_ALIAS] from [wrapKeys].
 *
 * Only the salt and the outer blob are stored, in [gateFile]. Both wraps must open for the
 * database key to come back, so the file is worthless off the device and needs a PBKDF2
 * guess per PIN on it. A wrong PIN, a missing file or a corrupt file all yield `null`; no
 * secret is ever logged.
 *
 * `gate.bin` layout (all integers big-endian):
 * ```
 * "DEALSGATE" (9 ASCII bytes) | version u8 = 1 |
 * saltLen i32 | salt |
 * blobLen i32 | blob = ivLen u8 | iv | outer AES-GCM ciphertext+tag
 * ```
 * The outer plaintext is the inner blob in the same `ivLen u8 | iv | ciphertext+tag` form,
 * whose plaintext is the [KEY_BYTES]-byte database key.
 *
 * Calling [setUp] again replaces the stored key: anything encrypted under the old one
 * becomes unreadable. [rewrap] changes the PIN and keeps the key.
 */
class KeyManager(
    context: Context,
    val gateFile: File = File(context.noBackupFilesDir, GATE_FILE_NAME),
    /** Also encrypts the gate's [PendingAttempts], under its own alias. */
    internal val wrapKeys: WrapKeyProvider = KeystoreWrapKeyProvider(context),
) {

    private val random = SecureRandom()

    /** True once [setUp] has stored a wrapped key. */
    fun isSetUp(): Boolean = gateFile.exists()

    /**
     * Generates a fresh database key for [pin] and stores it wrapped in [gateFile].
     * Throws if the Keystore or the file system fails; the PIN itself is never stored.
     */
    fun setUp(pin: String) {
        val databaseKey = ByteArray(KEY_BYTES).also(random::nextBytes)
        try {
            wrap(databaseKey, pin)
        } finally {
            Arrays.fill(databaseKey, 0)
        }
    }

    /**
     * Changes the PIN (#42): unwraps the database key with [currentPin] and stores the same key
     * wrapped under [newPin] with a fresh salt and IVs, so no data has to be re-encrypted
     * (design doc 3.3.4). Returns false, leaving [gateFile] untouched, when [currentPin] is wrong
     * or no key is stored. Throws if the Keystore or the file system fails; [gateFile] is
     * replaced atomically, so it then still holds the old wrap.
     */
    fun rewrap(currentPin: String, newPin: String): Boolean {
        val databaseKey = unlock(currentPin) ?: return false
        try {
            wrap(databaseKey, newPin)
            return true
        } finally {
            Arrays.fill(databaseKey, 0)
        }
    }

    /** Stores [databaseKey] wrapped under [pin] and the device key; the caller zeroes [databaseKey]. */
    private fun wrap(databaseKey: ByteArray, pin: String) {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val innerIv = ByteArray(GCM_IV_BYTES).also(random::nextBytes)
        var inner: ByteArray? = null
        try {
            val pinKey = derivePinKey(pin, salt)
            val innerCipher = Cipher.getInstance(TRANSFORMATION)
            innerCipher.init(Cipher.ENCRYPT_MODE, pinKey, GCMParameterSpec(GCM_TAG_BITS, innerIv))
            inner = packBlob(innerIv, innerCipher.doFinal(databaseKey))

            // Keystore keys demand randomized encryption: the cipher chooses the outer IV.
            val outerCipher = Cipher.getInstance(TRANSFORMATION)
            outerCipher.init(Cipher.ENCRYPT_MODE, wrapKeys.key(WRAP_ALIAS))
            val outer = packBlob(outerCipher.iv, outerCipher.doFinal(inner))

            writeAtomically(gateFile, encodeGate(salt, outer))
        } finally {
            inner?.let { Arrays.fill(it, 0) }
        }
    }

    /**
     * Returns the [KEY_BYTES]-byte database key, or `null` when [pin] is wrong or [gateFile] is
     * missing, short or corrupt. The caller owns the returned array and should zero it after use.
     */
    fun unlock(pin: String): ByteArray? {
        val stored = readGate() ?: return null
        var inner: ByteArray? = null
        try {
            val (outerIv, outerCiphertext) = unpackBlob(stored.outer) ?: return null
            val outerCipher = Cipher.getInstance(TRANSFORMATION)
            outerCipher.init(
                Cipher.DECRYPT_MODE,
                wrapKeys.key(WRAP_ALIAS),
                GCMParameterSpec(GCM_TAG_BITS, outerIv),
            )
            inner = outerCipher.doFinal(outerCiphertext)

            val (innerIv, innerCiphertext) = unpackBlob(inner) ?: return null
            val innerCipher = Cipher.getInstance(TRANSFORMATION)
            innerCipher.init(
                Cipher.DECRYPT_MODE,
                derivePinKey(pin, stored.salt),
                GCMParameterSpec(GCM_TAG_BITS, innerIv),
            )
            val databaseKey = innerCipher.doFinal(innerCiphertext)
            if (databaseKey.size != KEY_BYTES) {
                Arrays.fill(databaseKey, 0)
                return null
            }
            return databaseKey
        } catch (e: GeneralSecurityException) {
            // Includes AEADBadTagException: wrong PIN, foreign Keystore key or tampered file.
            return null
        } finally {
            inner?.let { Arrays.fill(it, 0) }
        }
    }

    private fun derivePinKey(pin: String, salt: ByteArray): SecretKey {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, PBKDF2_ITERATIONS, KEY_BYTES * 8)
        try {
            val raw = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
            try {
                return SecretKeySpec(raw, "AES")
            } finally {
                Arrays.fill(raw, 0)
            }
        } finally {
            spec.clearPassword()
            Arrays.fill(chars, '\u0000')
        }
    }

    private fun encodeGate(salt: ByteArray, outer: ByteArray): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.write(GATE_MAGIC)
            out.writeByte(GATE_VERSION)
            out.writeInt(salt.size)
            out.write(salt)
            out.writeInt(outer.size)
            out.write(outer)
        }
        return bytes.toByteArray()
    }

    private fun readGate(): StoredGate? {
        val bytes = try {
            if (!gateFile.isFile) return null
            gateFile.readBytes()
        } catch (e: IOException) {
            return null
        }
        return try {
            DataInputStream(bytes.inputStream()).use { input ->
                val magic = ByteArray(GATE_MAGIC.size)
                input.readFully(magic)
                if (!magic.contentEquals(GATE_MAGIC)) return null
                if (input.readUnsignedByte() != GATE_VERSION) return null
                val saltSize = input.readInt()
                if (saltSize != SALT_BYTES) return null
                val salt = ByteArray(saltSize).also { input.readFully(it) }
                val outerSize = input.readInt()
                if (outerSize <= 0 || outerSize != input.available()) return null
                StoredGate(salt, ByteArray(outerSize).also { input.readFully(it) })
            }
        } catch (e: IOException) {
            null
        }
    }

    private class StoredGate(val salt: ByteArray, val outer: ByteArray)

    companion object {
        const val WRAP_ALIAS = "deals_wrap"
        const val KEY_BYTES = 32
        const val SALT_BYTES = 16
        const val PBKDF2_ITERATIONS = 600_000
        const val GATE_FILE_NAME = "gate.bin"

        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val GATE_VERSION = 1
        private val GATE_MAGIC = "DEALSGATE".toByteArray(Charsets.US_ASCII)

        /** `ivLen u8 | iv | ciphertext` */
        private fun packBlob(iv: ByteArray, ciphertext: ByteArray): ByteArray {
            require(iv.size in 1..255) { "IV length out of range" }
            val blob = ByteArray(1 + iv.size + ciphertext.size)
            blob[0] = iv.size.toByte()
            iv.copyInto(blob, destinationOffset = 1)
            ciphertext.copyInto(blob, destinationOffset = 1 + iv.size)
            return blob
        }

        /** Inverse of [packBlob]; `null` if the IV is not a GCM-sized 12 bytes or no tag fits. */
        private fun unpackBlob(blob: ByteArray): Pair<ByteArray, ByteArray>? {
            if (blob.isEmpty()) return null
            val ivSize = blob[0].toInt() and 0xFF
            if (ivSize != GCM_IV_BYTES || blob.size < 1 + ivSize + GCM_TAG_BITS / 8) return null
            return blob.copyOfRange(1, 1 + ivSize) to blob.copyOfRange(1 + ivSize, blob.size)
        }
    }
}

/**
 * Replaces [file] with [bytes] atomically: writes and fsyncs a `.tmp` sibling, then moves it over
 * the target, so a crash never leaves a half-written gate or state file.
 * `Files.move(ATOMIC_MOVE)` is used instead of `File.renameTo` because it also replaces an
 * existing target on the Windows JVM that runs the Robolectric tests.
 */
internal fun writeAtomically(file: File, bytes: ByteArray) {
    val parent = file.absoluteFile.parentFile
    if (parent != null && !parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
        throw IOException("Cannot create directory for ${file.name}")
    }
    val tmp = File(file.absoluteFile.parentFile, file.name + ".tmp")
    try {
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.fd.sync()
        }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
    } catch (e: IOException) {
        tmp.delete()
        throw e
    }
}
