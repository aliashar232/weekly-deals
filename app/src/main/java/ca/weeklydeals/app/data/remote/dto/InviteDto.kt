package ca.weeklydeals.app.data.remote.dto

import com.google.firebase.Timestamp

/**
 * `invites/{hash of code}` (design doc 3.3.3.d, 3.3.6): a 20-character invite code that
 * expires after 24 hours. The document ID is the code's hash, so the code itself is never
 * stored. Created and redeemed directly through Firestore, without Cloud Functions.
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class InviteDto(
    var survivorUid: String = "",
    /** Empty until a trusted person redeems the code. */
    var trustedUid: String = "",
    var status: String = "",
    var expiresAt: Timestamp = Timestamp(0, 0),
)
