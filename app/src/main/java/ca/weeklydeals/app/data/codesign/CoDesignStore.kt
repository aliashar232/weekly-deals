package ca.weeklydeals.app.data.codesign

import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import ca.weeklydeals.app.data.crypto.writeAtomically
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Storage for co-design review session answers (story #109). */
interface CoDesignSessionStore {
    suspend fun load(): CoDesignAnswers
    suspend fun save(answers: CoDesignAnswers)
    suspend fun clear()
}

/**
 * Keeps co-design session answers in an AES-GCM encrypted file under `noBackupFilesDir`,
 * wrapped under a device-bound Android Keystore key — the same pattern as `PrivateSettingsStore`.
 */
class EncryptedCoDesignStore(
    private val file: File,
    private val wrapKeys: WrapKeyProvider,
) : CoDesignSessionStore {
    private val mutex = Mutex()

    override suspend fun load(): CoDesignAnswers = mutex.withLock {
        withContext(Dispatchers.IO) { read() }
    }

    override suspend fun save(answers: CoDesignAnswers) = mutex.withLock {
        withContext(Dispatchers.IO) { write(answers) }
    }

    override suspend fun clear() = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (file.exists()) {
                check(file.delete()) { "Could not delete co-design session file" }
            }
        }
    }

    private fun read(): CoDesignAnswers {
        if (!file.isFile) return CoDesignAnswers()
        val bytes = file.readBytes()
        require(bytes.size in 30..MAX_FILE_BYTES) { "Invalid co-design session data" }
        return DataInputStream(bytes.inputStream()).use { input ->
            check(input.readInt() == MAGIC)
            val version = input.readUnsignedByte()
            check(version == VERSION)
            val ivSize = input.readUnsignedByte()
            check(ivSize == 12)
            val iv = ByteArray(ivSize).also(input::readFully)
            val ciphertext = ByteArray(input.available()).also(input::readFully)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrapKeys.key(KEY_ALIAS), GCMParameterSpec(128, iv))
            val plaintext = cipher.doFinal(ciphertext)
            try {
                DataInputStream(plaintext.inputStream()).use { data ->
                    val currentStep = data.readInt().coerceAtLeast(0)
                    val count = data.readUnsignedByte()
                    check(count <= MAX_ENTRIES)
                    val entries = LinkedHashMap<String, CoDesignAnswer>(count)
                    repeat(count) {
                        val id = data.readUTF()
                        val hasChoice = data.readBoolean()
                        val choiceIndex = if (hasChoice) data.readInt() else null
                        val note = data.readUTF()
                        entries[id] = CoDesignAnswer(choiceIndex = choiceIndex, note = note).cleaned()
                    }
                    check(data.available() == 0)
                    CoDesignAnswers(entries = entries, currentStepIndex = currentStep)
                }
            } finally {
                plaintext.fill(0)
            }
        }
    }

    private fun write(answers: CoDesignAnswers) {
        val cleanedEntries = answers.entries
            .filterValues(CoDesignAnswer::isAnswered)
            .entries
            .take(MAX_ENTRIES)
        val secret = ByteArrayOutputStream().also { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(answers.currentStepIndex.coerceAtLeast(0))
                out.writeByte(cleanedEntries.size)
                cleanedEntries.forEach { (id, rawAnswer) ->
                    val answer = rawAnswer.cleaned()
                    out.writeUTF(id)
                    val choice = answer.choiceIndex
                    out.writeBoolean(choice != null)
                    if (choice != null) out.writeInt(choice)
                    out.writeUTF(answer.note)
                }
            }
        }.toByteArray()
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, wrapKeys.key(KEY_ALIAS))
            val ciphertext = cipher.doFinal(secret)
            val encoded = ByteArrayOutputStream().also { bytes ->
                DataOutputStream(bytes).use { out ->
                    out.writeInt(MAGIC)
                    out.writeByte(VERSION)
                    out.writeByte(cipher.iv.size)
                    out.write(cipher.iv)
                    out.write(ciphertext)
                }
            }.toByteArray()
            writeAtomically(file, encoded)
        } finally {
            secret.fill(0)
        }
    }

    companion object {
        const val FILE_NAME = "codesign_session.bin"
        const val KEY_ALIAS = "deals_codesign_session"
        private const val MAGIC = 0x44434453 // "DCDS"
        private const val VERSION = 1
        private const val MAX_ENTRIES = 32
        private const val MAX_FILE_BYTES = 65536
    }
}

/** In-memory store used in decoy mode and tests so nothing is written to disk. */
class InMemoryCoDesignStore(initial: CoDesignAnswers = CoDesignAnswers()) : CoDesignSessionStore {
    private var current: CoDesignAnswers = initial

    override suspend fun load(): CoDesignAnswers = current

    override suspend fun save(answers: CoDesignAnswers) {
        current = answers
    }

    override suspend fun clear() {
        current = CoDesignAnswers()
    }
}
