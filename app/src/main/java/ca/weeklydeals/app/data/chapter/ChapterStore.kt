package ca.weeklydeals.app.data.chapter

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Stores all Next Chapter state as a single AES-GCM encrypted JSON file (`chapter_state.bin`)
 * in `filesDir`, keyed from the unlocked session key. Calling [close] zero-fills the key material
 * so nothing can be read or written once the app locks.
 */
class ChapterStore(
    private val file: File,
    sessionKey: ByteArray,
) {
    private val lock = Any()
    private val keyBytes: ByteArray = deriveKey(sessionKey)
    @Volatile
    private var closed = false

    fun read(): ChapterState = synchronized(lock) {
        check(!closed) { "ChapterStore is locked" }
        if (!file.isFile) return ChapterState()
        val encoded = file.readBytes()
        if (encoded.size < 4 + 1 + GCM_IV_BYTES + GCM_TAG_BITS / 8) {
            throw GeneralSecurityException("Corrupt chapter state file")
        }
        DataInputStream(encoded.inputStream()).use { input ->
            val magic = input.readInt()
            val version = input.readUnsignedByte()
            if (magic != MAGIC || version != VERSION) {
                throw GeneralSecurityException("Unsupported chapter state format")
            }
            val iv = ByteArray(GCM_IV_BYTES).also(input::readFully)
            val ciphertext = ByteArray(input.available()).also(input::readFully)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plain = cipher.doFinal(ciphertext)
            try {
                ChapterStateJson.decode(plain.toString(Charsets.UTF_8))
            } finally {
                Arrays.fill(plain, 0)
            }
        }
    }

    fun write(state: ChapterState) = synchronized(lock) {
        check(!closed) { "ChapterStore is locked" }
        val plain = ChapterStateJson.encode(state).toByteArray(Charsets.UTF_8)
        try {
            val iv = ByteArray(GCM_IV_BYTES).also(SecureRandom()::nextBytes)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            val ciphertext = cipher.doFinal(plain)
            val output = ByteArrayOutputStream().also { bytes ->
                DataOutputStream(bytes).use { out ->
                    out.writeInt(MAGIC)
                    out.writeByte(VERSION)
                    out.write(iv)
                    out.write(ciphertext)
                }
            }.toByteArray()
            writeAtomically(file, output)
        } finally {
            Arrays.fill(plain, 0)
        }
    }

    fun close() = synchronized(lock) {
        if (!closed) {
            closed = true
            Arrays.fill(keyBytes, 0)
        }
    }

    companion object {
        const val FILE_NAME = "chapter_state.bin"
        private const val MAGIC = 0x44434850 // "DCHP"
        private const val VERSION = 1
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private val DOMAIN = "deals_chapter_state_v1".toByteArray(Charsets.US_ASCII)

        private fun deriveKey(sessionKey: ByteArray): ByteArray {
            require(sessionKey.isNotEmpty()) { "Session key must not be empty" }
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(DOMAIN)
            digest.update(sessionKey)
            return digest.digest()
        }

        private fun writeAtomically(file: File, bytes: ByteArray) {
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
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: IOException) {
                tmp.delete()
                throw e
            }
        }
    }
}
