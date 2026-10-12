package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.dao.DocumentDao
import ca.weeklydeals.app.data.local.dao.DocumentKeysetDao
import ca.weeklydeals.app.data.local.entity.DocCategory
import ca.weeklydeals.app.data.local.entity.DocumentEntity
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** A vault document's metadata together with its decrypted bytes. */
public class DecryptedDocument(
    public val document: DocumentEntity,
    public val bytes: ByteArray,
)

/**
 * The encrypted document vault (design doc 3.3.3.c).
 *
 * Each document's bytes are encrypted with [DocumentCipher] and written to
 * `docsDir/<id>.bin`; only the ciphertext ever touches disk. The row keeps the SHA-256 of the
 * plaintext so a later upload can be checked. Production passes `filesDir/docs/`; this class
 * never reads a `Context`, so tests can pass a temporary directory.
 */
public class DocumentRepository(
    private val documentDao: DocumentDao,
    keysetDao: DocumentKeysetDao,
    private val docsDir: File,
    private val clock: Clock = System::currentTimeMillis,
) {
    private val cipher = DocumentCipher(keysetDao)

    public fun observeAll(): Flow<List<DocumentEntity>> = documentDao.observeAll()

    public fun observeShared(): Flow<List<DocumentEntity>> = documentDao.observeShared()

    public suspend fun get(id: String): DocumentEntity? = documentDao.get(id)

    /**
     * Encrypts [bytes] into a new file and records it. [bytes] is zero-filled before this
     * returns, whether or not it succeeds; on failure the ciphertext file is removed too.
     */
    public suspend fun add(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        category: DocCategory = DocCategory.OTHER,
        shared: Boolean = false,
        sensitive: Boolean = false,
    ): DocumentEntity = withContext(Dispatchers.IO) {
        try {
            val id = UUID.randomUUID().toString()
            val sha256 = sha256Hex(bytes)
            val ciphertext = cipher.encrypt(bytes)
            if (!docsDir.mkdirs() && !docsDir.isDirectory) {
                throw IOException("Cannot create the document directory")
            }
            val file = File(docsDir, "$id.bin")
            try {
                file.writeBytes(ciphertext)
                val document = DocumentEntity(
                    id = id,
                    category = category,
                    fileName = fileName,
                    mimeType = mimeType,
                    encryptedPath = file.absolutePath,
                    sha256 = sha256,
                    sizeBytes = bytes.size.toLong(),
                    shared = shared,
                    createdAt = clock(),
                    sensitive = sensitive,
                )
                documentDao.insert(document)
                document
            } catch (e: Throwable) {
                file.delete()
                throw e
            }
        } finally {
            bytes.fill(0)
        }
    }

    /** Returns the decrypted bytes, or null when the document or its file does not exist. */
    public suspend fun read(id: String): ByteArray? = withContext(Dispatchers.IO) {
        documentDao.get(id)?.let { decrypt(it) }
    }

    public suspend fun setShared(id: String, shared: Boolean): Unit =
        documentDao.setShared(id, shared)

    /** Deletes the ciphertext file and then the row. Unknown ids are ignored. */
    public suspend fun delete(id: String): Unit = withContext(Dispatchers.IO) {
        val document = documentDao.get(id) ?: return@withContext
        File(document.encryptedPath).delete()
        documentDao.delete(id)
    }

    /**
     * Decrypted bytes of every document the survivor has marked shared, for upload. Documents
     * are only ever returned here when the survivor marked them shared; a shared row whose
     * file is missing is skipped.
     */
    public suspend fun sharedFiles(): List<DecryptedDocument> = withContext(Dispatchers.IO) {
        documentDao.observeShared().first().mapNotNull { document ->
            decrypt(document)?.let { DecryptedDocument(document, it) }
        }
    }

    private suspend fun decrypt(document: DocumentEntity): ByteArray? {
        val file = File(document.encryptedPath)
        if (!file.isFile) return null
        val bytes = cipher.decrypt(file.readBytes())
        if (bytes.size.toLong() != document.sizeBytes || sha256Hex(bytes) != document.sha256) {
            bytes.fill(0)
            throw IOException("Document integrity check failed")
        }
        return bytes
    }

    private companion object {
        val HEX = "0123456789abcdef".toCharArray()

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val out = CharArray(digest.size * 2)
            for (i in digest.indices) {
                val v = digest[i].toInt() and 0xFF
                out[i * 2] = HEX[v ushr 4]
                out[i * 2 + 1] = HEX[v and 0x0F]
            }
            return String(out)
        }
    }
}
