package ca.weeklydeals.app.data.outbox

import android.content.Context
import ca.weeklydeals.app.data.crypto.KeystoreWrapKeyProvider
import ca.weeklydeals.app.data.crypto.writeAtomically
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * Owns the SQLCipher key of [OutboxDatabase] (design doc 3.3.4).
 *
 * The outbox holds the only copies of unsent SOS alerts, so a locked-out app must still be able
 * to flush the queue. This key is therefore deliberately NOT PIN-protected: it is wrapped by the
 * AndroidKeyStore alias [WRAP_ALIAS] alone, because an SOS that cannot leave the device is worse
 * than the exposure of a queue that is readable without the PIN. The wrapped key lives in
 * `noBackupFilesDir/outbox.key`, which is also excluded from backup and device transfer
 * (`res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`), so it is worthless off the
 * device.
 *
 * `outbox.key` layout:
 * ```
 * "DEALSOBX" (8 ASCII bytes) | version u8 = 1 | iv (12 bytes) | AES-256-GCM ciphertext+tag
 * ```
 * The plaintext is the [KEY_BYTES]-byte outbox database key.
 */
object OutboxKeyStore {
    const val WRAP_ALIAS = "deals_outbox"
    const val FILE_NAME = "outbox.key"
    const val KEY_BYTES = 32

    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val VERSION = 1
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private val MAGIC = "DEALSOBX".toByteArray(Charsets.US_ASCII)
    private val HEADER_BYTES = MAGIC.size + 1

    /** The wrapped-key file, `noBackupFilesDir/outbox.key`. */
    fun file(context: Context): File = File(context.noBackupFilesDir, FILE_NAME)

    /**
     * Returns the outbox database key, creating and storing it on first use. The caller owns the
     * returned array. Throws [IllegalStateException] if the Keystore cannot wrap or unwrap the
     * key, or if the stored file is unreadable or corrupt.
     */
    @Synchronized
    fun key(context: Context): ByteArray {
        val file = file(context)
        return if (file.isFile) unwrap(context, file) else create(context, file)
    }

    private fun create(context: Context, file: File): ByteArray {
        val key = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
        try {
            // Keystore keys demand randomized encryption: the cipher chooses the IV.
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, KeystoreWrapKeyProvider(context).key(WRAP_ALIAS))
            val iv = cipher.iv
            check(iv != null && iv.size == GCM_IV_BYTES) { "Outbox key wrap produced an unexpected IV" }
            val ciphertext = cipher.doFinal(key)
            val bytes = ByteArray(HEADER_BYTES + iv.size + ciphertext.size)
            MAGIC.copyInto(bytes)
            bytes[MAGIC.size] = VERSION.toByte()
            iv.copyInto(bytes, destinationOffset = HEADER_BYTES)
            ciphertext.copyInto(bytes, destinationOffset = HEADER_BYTES + iv.size)
            writeAtomically(file, bytes)
            return key
        } catch (e: GeneralSecurityException) {
            Arrays.fill(key, 0)
            throw IllegalStateException("Cannot wrap the outbox key with Keystore alias '$WRAP_ALIAS'", e)
        } catch (e: IOException) {
            Arrays.fill(key, 0)
            throw IllegalStateException("Cannot store the wrapped outbox key in $FILE_NAME", e)
        } catch (e: IllegalStateException) {
            Arrays.fill(key, 0)
            throw e
        }
    }

    private fun unwrap(context: Context, file: File): ByteArray {
        val bytes = try {
            file.readBytes()
        } catch (e: IOException) {
            throw IllegalStateException("Cannot read the wrapped outbox key in $FILE_NAME", e)
        }
        check(
            bytes.size >= HEADER_BYTES + GCM_IV_BYTES + GCM_TAG_BITS / 8 &&
                bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC) &&
                (bytes[MAGIC.size].toInt() and 0xFF) == VERSION,
        ) { "$FILE_NAME is corrupt or has an unknown version" }
        val key = try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                KeystoreWrapKeyProvider(context).key(WRAP_ALIAS),
                GCMParameterSpec(GCM_TAG_BITS, bytes, HEADER_BYTES, GCM_IV_BYTES),
            )
            cipher.doFinal(bytes, HEADER_BYTES + GCM_IV_BYTES, bytes.size - HEADER_BYTES - GCM_IV_BYTES)
        } catch (e: GeneralSecurityException) {
            // Includes AEADBadTagException: a foreign Keystore key or a tampered file.
            throw IllegalStateException("Cannot unwrap the outbox key with Keystore alias '$WRAP_ALIAS'", e)
        }
        if (key.size != KEY_BYTES) {
            Arrays.fill(key, 0)
            throw IllegalStateException("$FILE_NAME holds a key of the wrong length")
        }
        return key
    }
}
