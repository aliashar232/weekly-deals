package ca.weeklydeals.app.data.remote

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Per-account P-256 ECDH plus AES-256-GCM for conversation messages. Private key material is
 * wrapped by a non-exportable Android Keystore AES key; only public keys are sent to Firebase.
 * A peer key is learned from the accepted Firestore pairing, never from an untrusted message.
 */
class AndroidConversationMessageCipher(
    context: Context,
    private val userId: () -> String,
) : ConversationMessageCipher {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val peerPublicKeys = ConcurrentHashMap<String, String>()
    private val random = SecureRandom()

    fun publicKeyForCurrentUser(): String {
        val uid = userId().takeIf(String::isNotBlank)
            ?: throw IllegalStateException("Sign in to set up message encryption.")
        val pair = loadOrCreateKeyPair(uid)
        return Base64.encodeToString(pair.public.encoded, Base64.NO_WRAP)
    }

    fun requireCurrentPublicKey(expected: String) {
        check(publicKeyForCurrentUser() == expected) {
            "This device’s message key no longer matches the pairing. Reconnect this trusted contact to continue."
        }
    }

    fun rememberPeerKey(conversationId: String, publicKey: String) {
        require(conversationId.isNotBlank())
        validatePublicKey(publicKey)
        peerPublicKeys[conversationId] = publicKey
    }

    override suspend fun encrypt(remoteConversationId: String, plaintext: String): String {
        val key = conversationKey(remoteConversationId)
        val nonce = ByteArray(GCM_NONCE_BYTES).also(random::nextBytes)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
            cipher.updateAAD(aad(remoteConversationId))
            val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val payload = ByteBuffer.allocate(1 + nonce.size + encrypted.size)
                .put(VERSION)
                .put(nonce)
                .put(encrypted)
                .array()
            Base64.encodeToString(payload, Base64.NO_WRAP)
        } finally {
            key.fill(0)
        }
    }

    override suspend fun decrypt(remoteConversationId: String, ciphertext: String): String {
        val payload = try {
            Base64.decode(ciphertext, Base64.NO_WRAP)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("Message payload is not valid base64.", error)
        }
        require(payload.size >= MIN_PAYLOAD_BYTES && payload[0] == VERSION) { "Unsupported encrypted message." }
        val nonce = payload.copyOfRange(1, 1 + GCM_NONCE_BYTES)
        val encrypted = payload.copyOfRange(1 + GCM_NONCE_BYTES, payload.size)
        val key = conversationKey(remoteConversationId)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
            cipher.updateAAD(aad(remoteConversationId))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } finally {
            key.fill(0)
            payload.fill(0)
        }
    }

    private fun conversationKey(conversationId: String): ByteArray {
        require(conversationId.isNotBlank()) { "Remote conversation ID is blank." }
        val uid = userId().takeIf(String::isNotBlank)
            ?: throw IllegalStateException("Sign in to use message encryption.")
        val peerEncoded = peerPublicKeys[conversationId]
            ?: throw IllegalStateException("This conversation’s encryption key is not available yet.")
        val privateKey = loadOrCreateKeyPair(uid).private
        val peerKey = validatePublicKey(peerEncoded)
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(privateKey)
        agreement.doPhase(peerKey, true)
        val sharedSecret = agreement.generateSecret()
        val salt = MessageDigest.getInstance("SHA-256").digest(conversationId.toByteArray(Charsets.UTF_8))
        return try {
            hkdfSha256(sharedSecret, salt, HKDF_INFO)
        } finally {
            sharedSecret.fill(0)
            salt.fill(0)
        }
    }

    // The offline address book and accepted notes share the account's device-bound wrapping key.
    // All account-specific labels, pairing IDs and content are inside the authenticated ciphertext.
    internal fun offlineData(update: ((org.json.JSONObject) -> Unit)? = null): org.json.JSONObject = synchronized(keyLock) {
        val account = userId().also { check(it.isNotBlank()) }
        val suffix = sha256(account).take(32)
        val name = "offline_book_" + suffix
        val aad = name.toByteArray()
        val encoded = preferences.getString(name, null)
        val book = if (encoded == null) org.json.JSONObject() else {
            val wrapped = Base64.decode(encoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrappingKey(suffix), GCMParameterSpec(128, wrapped, 0, 12))
            cipher.updateAAD(aad)
            val plain = cipher.doFinal(wrapped, 12, wrapped.size - 12)
            try { org.json.JSONObject(String(plain, Charsets.UTF_8)) } finally { plain.fill(0) }
        }
        if (update != null) {
            update(book)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, wrappingKey(suffix))
            cipher.updateAAD(aad)
            val plain = book.toString().toByteArray()
            try {
                check(preferences.edit().putString(name, Base64.encodeToString(cipher.iv + cipher.doFinal(plain), Base64.NO_WRAP)).commit())
            } finally { plain.fill(0) }
        }
        book
    }

    private fun loadOrCreateKeyPair(uid: String): KeyPair = synchronized(keyLock) {
        val suffix = sha256(uid).take(32)
        val encodedPrivate = preferences.getString(PRIVATE_KEY_PREFIX + suffix, null)
        val encodedPublic = preferences.getString(PUBLIC_KEY_PREFIX + suffix, null)
        if (encodedPrivate != null && encodedPublic != null) {
            val wrapped = Base64.decode(encodedPrivate, Base64.NO_WRAP)
            try {
                val iv = wrapped.copyOfRange(0, WRAP_NONCE_BYTES)
                val encrypted = wrapped.copyOfRange(WRAP_NONCE_BYTES, wrapped.size)
                val unwrap = Cipher.getInstance("AES/GCM/NoPadding")
                unwrap.init(Cipher.DECRYPT_MODE, wrappingKey(suffix), GCMParameterSpec(GCM_TAG_BITS, iv))
                val privateBytes = unwrap.doFinal(encrypted)
                try {
                    val privateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(privateBytes))
                    val publicKey = validatePublicKey(encodedPublic)
                    return@synchronized KeyPair(publicKey, privateKey)
                } finally {
                    privateBytes.fill(0)
                    iv.fill(0)
                    encrypted.fill(0)
                }
            } finally {
                wrapped.fill(0)
            }
        }

        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec(CURVE), random)
        val generated = generator.generateKeyPair()
        val wrap = Cipher.getInstance("AES/GCM/NoPadding")
        wrap.init(Cipher.ENCRYPT_MODE, wrappingKey(suffix), random)
        val privateBytes = generated.private.encoded
        try {
            val encrypted = wrap.doFinal(privateBytes)
            val wrapped = ByteBuffer.allocate(wrap.iv.size + encrypted.size).put(wrap.iv).put(encrypted).array()
            val stored = preferences.edit()
                .putString(PRIVATE_KEY_PREFIX + suffix, Base64.encodeToString(wrapped, Base64.NO_WRAP))
                .putString(PUBLIC_KEY_PREFIX + suffix, Base64.encodeToString(generated.public.encoded, Base64.NO_WRAP))
                .commit()
            wrapped.fill(0)
            encrypted.fill(0)
            check(stored) { "Could not store the local message key." }
        } finally {
            privateBytes.fill(0)
        }
        generated
    }

    private fun wrappingKey(suffix: String): java.security.Key {
        val alias = WRAPPING_KEY_PREFIX + suffix
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(alias, null) as? javax.crypto.SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun validatePublicKey(encoded: String): java.security.PublicKey {
        val bytes = try {
            Base64.decode(encoded, Base64.NO_WRAP)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("Peer message key is invalid.", error)
        }
        require(bytes.size in 64..512) { "Peer message key is invalid." }
        return try {
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
            bytes.fill(0)
            key
        } catch (error: Exception) {
            bytes.fill(0)
            throw IllegalArgumentException("Peer message key is invalid.", error)
        }
    }

    private fun hkdfSha256(input: ByteArray, salt: ByteArray, info: ByteArray): ByteArray {
        val extract = Mac.getInstance("HmacSHA256")
        extract.init(SecretKeySpec(salt, "HmacSHA256"))
        val pseudorandomKey = extract.doFinal(input)
        return try {
            val expand = Mac.getInstance("HmacSHA256")
            expand.init(SecretKeySpec(pseudorandomKey, "HmacSHA256"))
            expand.update(info)
            expand.update(1.toByte())
            expand.doFinal().copyOf(AES_KEY_BYTES)
        } finally {
            pseudorandomKey.fill(0)
        }
    }

    private fun aad(conversationId: String): ByteArray = "$AAD_PREFIX$conversationId".toByteArray(Charsets.UTF_8)

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    companion object {
        /** Read by Data Erase (13.2), which deletes these preferences and wrapping keys. */
        const val PREFERENCES = "message_key_material_v1"
        const val WRAPPING_KEY_PREFIX = "weeklydeals.message.wrap."

        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val CURVE = "secp256r1"
        private const val VERSION: Byte = 1
        private const val AES_KEY_BYTES = 32
        private const val GCM_TAG_BITS = 128
        private const val GCM_NONCE_BYTES = 12
        private const val WRAP_NONCE_BYTES = 12
        private const val MIN_PAYLOAD_BYTES = 1 + GCM_NONCE_BYTES + 16
        private const val AAD_PREFIX = "weeklydeals-message-v1:"
        private const val PRIVATE_KEY_PREFIX = "private-"
        private const val PUBLIC_KEY_PREFIX = "public-"
        private val HKDF_INFO = "weeklydeals-message-v1".toByteArray(Charsets.UTF_8)
        private val keyLock = Any()
    }
}
