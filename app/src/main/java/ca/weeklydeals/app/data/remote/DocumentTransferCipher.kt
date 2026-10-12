package ca.weeklydeals.app.data.remote

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Separate per-share keys: the vault's Tink keyset is never exported. */
object DocumentTransferCipher {
    const val MAX_BYTES = 8 * 1024 * 1024
    fun newKey() = ByteArray(32).also { SecureRandom().nextBytes(it) }
    fun encrypt(id: String, plaintext: ByteArray, key: ByteArray): ByteArray {
        require(plaintext.size <= MAX_BYTES && key.size == 32)
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(id.toByteArray())
        return byteArrayOf(1) + nonce + cipher.doFinal(plaintext)
    }
    fun decrypt(id: String, encrypted: ByteArray, key: ByteArray): ByteArray {
        require(encrypted.size in 29..(MAX_BYTES + 29) && encrypted[0] == 1.toByte() && key.size == 32)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, encrypted.copyOfRange(1, 13)))
        cipher.updateAAD(id.toByteArray())
        return cipher.doFinal(encrypted, 13, encrypted.size - 13)
    }
}
