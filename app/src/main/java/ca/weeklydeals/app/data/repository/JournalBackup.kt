package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.local.entity.NoteType
import java.io.*
import java.security.SecureRandom
import javax.crypto.*
import javax.crypto.spec.*

/** Version 1 contains journal text only. No pairing IDs, access grants or photos travel in a backup. */
internal object JournalBackup {
    const val MAX_BYTES = 8 * 1024 * 1024
    private val header = "WDJB1".toByteArray(Charsets.US_ASCII)
    private val random = SecureRandom()
    private fun cipher(mode: Int, pass: CharArray, salt: ByteArray, iv: ByteArray): Cipher {
        val spec = PBEKeySpec(pass, salt, 600_000, 256)
        val key = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
            finally { spec.clearPassword() }
        return try { Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            updateAAD(header)
        } } finally { key.fill(0) }
    }
    fun encode(rows: List<NoteEntity>, pass: CharArray): ByteArray {
        require(pass.size >= 12 && rows.size <= 10000)
        val content = ByteArrayOutputStream()
        DataOutputStream(content).use { out ->
            out.writeInt(rows.size)
            rows.forEach {
                out.writeUTF(it.id); out.writeUTF(it.type.name)
                for (value in listOf(it.title,it.body)) {
                    val bytes = value.toByteArray()
                    try {
                        require(content.size().toLong() + bytes.size + 64 < MAX_BYTES)
                        out.writeInt(bytes.size); out.write(bytes)
                    } finally { bytes.fill(0) }
                }
                out.writeLong(it.createdAt); out.writeLong(it.updatedAt)
            }
        }
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val plain = content.toByteArray()
        return try { header + salt + iv + cipher(Cipher.ENCRYPT_MODE, pass, salt, iv).doFinal(plain) }
            finally { plain.fill(0) }
    }
    fun decode(file: ByteArray, pass: CharArray): List<NoteEntity> {
        require(file.size in 49..MAX_BYTES && file.copyOfRange(0, 5).contentEquals(header))
        val plain = cipher(Cipher.DECRYPT_MODE, pass, file.copyOfRange(5,21), file.copyOfRange(21,33))
            .doFinal(file, 33, file.size - 33)
        try {
            val input = DataInputStream(plain.inputStream())
            fun string(): String {
                val size = input.readInt()
                require(size in 0..input.available())
                return ByteArray(size).also(input::readFully).let { try { String(it, Charsets.UTF_8) } finally { it.fill(0) } }
            }
            val count = input.readInt().also { require(it in 0..10000) }
            val ids = mutableSetOf<String>()
            return List(count) {
                val id = input.readUTF()
                require(id.matches(Regex("[A-Za-z0-9_-]{1,128}")) && ids.add(id))
                NoteEntity(id, NoteType.valueOf(input.readUTF()), string(), string(), input.readLong(), input.readLong())
            }.also { require(input.available() == 0) }
        } finally { plain.fill(0) }
    }
}
