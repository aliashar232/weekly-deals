package ca.weeklydeals.app.data.remote.dto

import com.google.firebase.Timestamp

/**
 * `userStatus/{survivorUid}` (backlog 35.2). Written only by Cloud Functions; readable by the
 * survivor and admins. Kept out of `users/{uid}` because that document must stay role-only.
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class UserStatusDto(
    /** A `UserStatus.wire` value: `safe` or `in_danger`. */
    var status: String = "",
    var lastSeenAt: Timestamp? = null,
    var activeAlertId: String? = null,
    var assignedStaffUid: String? = null,
    var updatedAt: Timestamp = Timestamp(0, 0),
)

/**
 * `staffProfiles/{adminUid}` (backlog 35.4): the work contact details of a support staff
 * member. Written only by Cloud Functions; readable by admins.
 */
data class StaffProfileDto(
    var displayName: String = "",
    var title: String = "",
    var phone: String = "",
    var email: String = "",
    var updatedAt: Timestamp = Timestamp(0, 0),
)
