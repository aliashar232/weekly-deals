package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.dao.DocumentKeysetDao
import ca.weeklydeals.app.data.local.entity.DocumentKeysetEntity
import com.google.crypto.tink.Aead
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import java.security.GeneralSecurityException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Tink AES-256-GCM AEAD for vault documents (design doc 3.3.3.c).
 *
 * The one keyset lives in the `document_keyset` table, i.e. inside the SQLCipher database, so
 * it is protected by the PIN-derived database key and needs no second wrapping layer. It is
 * generated on first use. A stored keyset that cannot be parsed throws [IllegalStateException]
 * instead of being regenerated, because a new keyset would make every existing document
 * undecryptable.
 */
public class DocumentCipher(private val keysetDao: DocumentKeysetDao) {
    private val loadLock = Mutex()

    @Volatile
    private var aead: Aead? = null

    /** Encrypts [plaintext]; the result carries its own nonce and authentication tag. */
    public suspend fun encrypt(plaintext: ByteArray): ByteArray =
        aead().encrypt(plaintext, ASSOCIATED_DATA)

    /** Decrypts output of [encrypt]; throws [GeneralSecurityException] if it was tampered with. */
    public suspend fun decrypt(ciphertext: ByteArray): ByteArray =
        aead().decrypt(ciphertext, ASSOCIATED_DATA)

    private suspend fun aead(): Aead {
        aead?.let { return it }
        return loadLock.withLock { aead ?: load().also { aead = it } }
    }

    private suspend fun load(): Aead {
        AeadConfig.register()
        val stored = keysetDao.get() ?: createKeyset()
        return try {
            TinkProtoKeysetFormat.parseKeyset(stored.keyset, InsecureSecretKeyAccess.get())
                .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        } catch (e: GeneralSecurityException) {
            throw IllegalStateException(
                "Document keyset is corrupt; not regenerating it because existing documents " +
                    "would become undecryptable",
                e,
            )
        } finally {
            stored.keyset.fill(0)
        }
    }

    /**
     * Generates and stores a keyset unless one already exists, then returns the stored row.
     * The insert ignores conflicts, so a concurrent first use can never replace a keyset.
     */
    private suspend fun createKeyset(): DocumentKeysetEntity {
        val handle = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM)
        val bytes = TinkProtoKeysetFormat.serializeKeyset(handle, InsecureSecretKeyAccess.get())
        try {
            keysetDao.insertIfAbsent(DocumentKeysetEntity(keyset = bytes))
        } finally {
            bytes.fill(0)
        }
        return checkNotNull(keysetDao.get()) { "Document keyset was not stored" }
    }

    private companion object {
        val ASSOCIATED_DATA = ByteArray(0)
    }
}
