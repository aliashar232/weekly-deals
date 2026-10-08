package ca.weeklydeals.app.data.remote.dto

import com.google.firebase.Timestamp

/**
 * `users/{uid}` (design doc 3.3.3.d), written only by the `completeSignUp` and
 * `setAdminRole` functions. Admins can read this document, so it holds only the role and
 * creation time; display name and push tokens are private and must not be added here
 * (see the `users` comment in firebase/firestore.rules).
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class UserDto(
    /** The role claim: `survivor`, `trusted` or `admin` (see `data.auth.Role`). */
    var role: String = "",
    var createdAt: Timestamp = Timestamp(0, 0),
)
