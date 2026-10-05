package ca.weeklydeals.app.data.crypto

import javax.crypto.SecretKey

/**
 * Supplies the AES-GCM key that forms the outer wrap around stored secrets (design doc 3.3.4).
 * Production uses [KeystoreWrapKeyProvider]; unit tests inject a software AES key because
 * Robolectric has no AndroidKeyStore.
 */
fun interface WrapKeyProvider {
    /** Returns the AES key for [alias], creating it on first use. */
    fun key(alias: String): SecretKey
}
