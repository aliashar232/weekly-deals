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

/**
 * Medical details a survivor attached to an active alert, from `alerts/{alertId}/medical/info`
 * (38.2). Security Rules allow the read only while the alert is active.
 */
data class AlertMedical(
    val allergies: String? = null,
    val conditions: String? = null,
    val medications: String? = null,
    val notes: String? = null,
) {
    val isEmpty: Boolean get() = listOf(allergies, conditions, medications, notes).all { it.isNullOrBlank() }
}

/** How urgent a survivor's case is on the admin dashboard (#62, design doc 2.7.8). */
enum class CaseTier {
    /** In danger or with an open alert. */
    ACTIVE_ALERT,

    /** An alert in the last [AdminData.RECENT_WINDOW_MS], now resolved. */
    RECENT_ALERT,

    /** No alert in that window. */
    QUIET,
}

/** A survivor's [tier] and the time of their newest alert in the window, if any. */
data class CasePriority(val tier: CaseTier, val lastAlertAt: Long?)

/** The numbers at the top of the dashboard (62.2). */
data class CaseCounts(
    val openAlerts: Int = 0,
    val inDanger: Int = 0,
    /** Seen or alerted within [AdminData.RECENT_WINDOW_MS]. */
    val activeThisWeek: Int = 0,
    val totalUsers: Int = 0,
)

/** A survivor's shared position from `liveLocations/{uid}`. */
data class LiveLocationEntry(
    val uid: String,
    val reading: LocationReading,
)
