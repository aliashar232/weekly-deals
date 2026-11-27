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
 * The duress PIN (story 92): `#` and six digits typed into the cover search bar that open a
 * believable decoy space instead of the real one. It must be checked while the app is locked, so
 * like [AlertCode] it lives in its own Keystore-wrapped file rather than the PIN-protected database.
 *
 * Never stored in plain text: [file] holds a random salt and SHA-256(salt + code), AES-GCM
 * encrypted under the device-bound Keystore key [ALIAS]. A copy of the file is worthless off the phone.
 *
 * Reading is best effort: a missing, corrupt or unreadable file means no duress PIN is set, and
 * [matches] never throws. Crashing the cover would reveal the hidden app.
 *
 * `duress_pin.bin` layout: `"DEALSDUR" (8 ASCII bytes) | version u8 = 1 | ivLen u8 | iv |
 * AES-GCM ciphertext+tag`, whose plaintext is a 16-byte salt and the 32-byte digest.
 */
class DuressPin(
    private val file: File,
    private val wrapKeys: WrapKeyProvider,
) {
    private val random = SecureRandom()

    /** True when a duress PIN has been saved. */
    fun isSet(): Boolean = file.isFile

    /** Saves [code] (six digits, without the `#`). Throws if the Keystore or storage fails. */
    fun set(code: String) {
        require(PasscodeGate.CODE.matches("#$code")) { "A duress PIN is six digits" }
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

    /** Removes the duress PIN. */
    fun clear() {
        file.delete()
    }

    /** True only when [code] (six digits, without the `#`) is the saved duress PIN. Never throws. */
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
        const val FILE_NAME = "duress_pin.bin"
        const val ALIAS = "deals_duress_pin"

        private const val SALT_BYTES = 16
        private const val DIGEST_BYTES = 32
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val VERSION = 1
        private val MAGIC = "DEALSDUR".toByteArray(Charsets.US_ASCII)
    }
}

/** What the decoy space is made of, picked by the survivor so it matches her real life. */
data class DuressConfig(
    /** Also send a silent alert to trusted contacts when the duress PIN is used. Off by default. */
    val silentAlert: Boolean = false,
    /** Names for the decoy contacts; blank entries are dropped. */
    val contactNames: List<String> = emptyList(),
    /** Titles for the decoy notes; blank entries are dropped. */
    val noteTitles: List<String> = emptyList(),
) {
    /** Trimmed, de-blanked and capped copy, so storage and the seeder never see junk. */
    fun cleaned() = DuressConfig(
        silentAlert,
        contactNames.map(::tidy).filter(String::isNotEmpty).take(MAX_CONTACTS),
        noteTitles.map(::tidy).filter(String::isNotEmpty).take(MAX_NOTES),
    )

    companion object {
        const val MAX_CONTACTS = 3
        const val MAX_NOTES = 3
        const val MAX_LENGTH = 40

        private fun tidy(text: String) = text.replace(Regex("[\\r\\n\\u0000]+"), " ").trim().take(MAX_LENGTH)
    }
}

/**
 * The duress options, in a Keystore-wrapped file so the gate can read them while the app is
 * locked. Like [DuressPin], reading never throws: any problem means the defaults.
 *
 * `duress_config.bin` layout: `"DEALSDCF" | version u8 = 1 | ivLen u8 | iv | ciphertext+tag`; the
 * plaintext is UTF-8 lines: `silent=0|1`, then `C:<name>` and `N:<title>` lines.
 */
class DuressConfigStore(
    private val file: File,
    private val wrapKeys: WrapKeyProvider,
) {
    /** The saved options, or the defaults when nothing usable is stored. Never throws. */
    fun read(): DuressConfig {
        val bytes = try {
            if (!file.isFile) return DuressConfig()
            file.readBytes()
        } catch (e: IOException) {
            return DuressConfig()
        }
        return try {
            DataInputStream(bytes.inputStream()).use { input ->
                val magic = ByteArray(MAGIC.size)
                input.readFully(magic)
                if (!magic.contentEquals(MAGIC)) return DuressConfig()
                if (input.readUnsignedByte() != VERSION) return DuressConfig()
                val iv = ByteArray(input.readUnsignedByte()).also { input.readFully(it) }
                val ciphertext = ByteArray(input.available()).also { input.readFully(it) }
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, wrapKeys.key(ALIAS), GCMParameterSpec(GCM_TAG_BITS, iv))
                parse(cipher.doFinal(ciphertext).toString(Charsets.UTF_8))
            }
        } catch (e: IOException) {
            DuressConfig()
        } catch (e: GeneralSecurityException) {
            DuressConfig()
        } catch (e: RuntimeException) {
            DuressConfig()
        }
    }

    /** Saves [config]. Throws if the Keystore or storage fails. */
    fun write(config: DuressConfig) {
        val clean = config.cleaned()
        val text = buildString {
            append("silent=").append(if (clean.silentAlert) '1' else '0').append('\n')
            clean.contactNames.forEach { append("C:").append(it).append('\n') }
            clean.noteTitles.forEach { append("N:").append(it).append('\n') }
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrapKeys.key(ALIAS))
        val ciphertext = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.write(MAGIC)
            out.writeByte(VERSION)
            out.writeByte(cipher.iv.size)
            out.write(cipher.iv)
            out.write(ciphertext)
        }
        writeAtomically(file, bytes.toByteArray())
    }

    fun clear() {
        file.delete()
    }

    private fun parse(text: String): DuressConfig {
        var silent = false
        val contacts = mutableListOf<String>()
        val notes = mutableListOf<String>()
        text.lineSequence().forEach { line ->
            when {
                line == "silent=1" -> silent = true
                line.startsWith("C:") -> contacts += line.substring(2)
                line.startsWith("N:") -> notes += line.substring(2)
            }
        }
        return DuressConfig(silent, contacts, notes).cleaned()
    }

    companion object {
        const val FILE_NAME = "duress_config.bin"
        const val ALIAS = "deals_duress_config"

        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val VERSION = 1
        private val MAGIC = "DEALSDCF".toByteArray(Charsets.US_ASCII)
    }
}

/** Why a duress PIN was not saved. */
enum class DuressSetResult { Saved, SameAsPrivacyPin, SameAsAlertCode, Failed }

/** The duress PIN as Settings sees it (story 92); `AppContainer` implements it. */
interface DuressSettings {
    suspend fun isSet(): Boolean

    /** Saves [pin] unless it is the Privacy PIN or the alert code; nothing is saved then. */
    suspend fun set(pin: String): DuressSetResult

    /** Removes the duress PIN. The decoy options stay, so a later PIN can reuse them. */
    suspend fun clear()

    suspend fun config(): DuressConfig

    suspend fun saveConfig(config: DuressConfig): Boolean
}
