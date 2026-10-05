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
     * Tink AEAD ciphertext of the message text, encoded as base64 without line breaks.
     * Never plaintext; decode with [ciphertextBytes] and decrypt on the phone.
     */
    var body: String = "",
    /** Server time; writers should send `FieldValue.serverTimestamp()` instead of a client clock. */
    var sentAt: Timestamp = Timestamp(0, 0),
)

/** The raw Tink ciphertext held in [MessageDto.body]. */
fun MessageDto.ciphertextBytes(): ByteArray = Base64.decode(body, Base64.NO_WRAP)
