package ca.weeklydeals.app.data.remote.dto

import android.util.Base64
import com.google.firebase.Timestamp

/**
 * `conversations/{id}/messages/{id}` (design doc 3.3.3.d). Messages are append-only:
 * rules allow create by a member whose uid is [senderUid], and never update or delete.
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class MessageDto(
    var senderUid: String = "",
    /**
     * Versioned AES-256-GCM ciphertext derived from the paired devices' P-256 ECDH keys,
     * encoded as base64 without line breaks. Never plaintext.
     */
    var body: String = "",
    /** Server time; writers should send `FieldValue.serverTimestamp()` instead of a client clock. */
    var sentAt: Timestamp = Timestamp(0, 0),
    /**
     * Set only on a disappearing message (#18): when the server deletes it (backlog 18.2).
     * The phones use the copy encrypted in [body]; this one is for Firestore, which cannot read it.
     */
    var expiresAt: Timestamp? = null,
)

/** The raw encrypted payload held in [MessageDto.body]. */
fun MessageDto.ciphertextBytes(): ByteArray = Base64.decode(body, Base64.NO_WRAP)
