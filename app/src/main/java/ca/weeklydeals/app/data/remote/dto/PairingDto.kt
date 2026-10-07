package ca.weeklydeals.app.data.remote.dto

import com.google.firebase.Timestamp

/**
 * `pairings/{id}` (design doc 3.3.3.d): the link between a survivor and a trusted person.
 * Created only by the invite functions; clients cannot read or write it directly.
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class PairingDto(
    var survivorUid: String = "",
    var trustedUid: String = "",
    var status: String = "",
    var expiresAt: Timestamp = Timestamp(0, 0),
)
