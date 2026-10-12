package ca.weeklydeals.app.data.admin

import ca.weeklydeals.app.data.location.LocationReading

/** A survivor's status on the admin dashboard (backlog 35.2), stored in `userStatus/{uid}.status`. */
enum class UserStatus(val wire: String) {
    SAFE("safe"),
    IN_DANGER("in_danger"),

    /** No status document yet, or a value this app version does not know. */
    UNKNOWN("unknown");

    companion object {
        fun fromWire(value: Any?): UserStatus = entries.firstOrNull { it.wire == value } ?: UNKNOWN
    }
}

/** One row of the admin user list. Holds no name or email: the backend stores none for survivors. */
data class UserStatusEntry(
    val uid: String,
    val status: UserStatus,
    /** Last location update or alert from this user, epoch ms; null if never seen. */
    val lastSeenAt: Long?,
    val activeAlertId: String?,
    val assignedStaffUid: String?,
)

/** An alert from `alerts/{alertId}` (see `AlertDto`). [location] is null when the alert had no fix. */
data class AlertEntry(
    val id: String,
    val survivorUid: String,
    val status: String,
    val location: LocationReading?,
    val createdAt: Long,
)

/** Work contact details of a support staff member (an admin account), from `staffProfiles/{uid}`. */
data class StaffProfile(
    val uid: String,
    val displayName: String,
    val title: String,
    val phone: String,
    val email: String,
)

/** A survivor's shared position from `liveLocations/{uid}`. */
data class LiveLocationEntry(
    val uid: String,
    val reading: LocationReading,
)
