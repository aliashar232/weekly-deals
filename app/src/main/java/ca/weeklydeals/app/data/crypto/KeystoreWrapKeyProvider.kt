package ca.weeklydeals.app.data.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * [WrapKeyProvider] backed by a non-exportable AES-256-GCM key in AndroidKeyStore
 * (design doc 3.3.4). The key never leaves secure hardware, so a copied `gate.bin` is useless
 * off the device. No user authentication is required by the Keystore: the PIN is checked by
 * the PBKDF2 inner wrap instead, which keeps the unlock path free of system auth prompts
 * that would reveal the app.
 *
 * Keystore keys require randomized encryption, so callers MUST let the cipher pick the IV
 * when encrypting (`cipher.init(ENCRYPT_MODE, key)`, then read `cipher.iv`).
 */
class KeystoreWrapKeyProvider(
    @Suppress("UNUSED_PARAMETER") context: Context,
) : WrapKeyProvider {

    override fun key(alias: String): SecretKey = synchronized(LOCK) {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            (keyStore.getKey(alias, null) as? SecretKey) ?: generate(alias)
        } catch (e: GeneralSecurityException) {
            throw IllegalStateException("AndroidKeyStore is unavailable for alias '$alias'", e)
        } catch (e: IOException) {
            throw IllegalStateException("AndroidKeyStore is unavailable for alias '$alias'", e)
        } catch (e: ProviderException) {
            throw IllegalStateException("AndroidKeyStore is unavailable for alias '$alias'", e)
        }
    }

    private fun generate(alias: String): SecretKey {
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE_BITS)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(false)
            .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_SIZE_BITS = 256

        /** Serialises get-or-create across instances so two callers never race to generate. */
        val LOCK = Any()
    }
}
