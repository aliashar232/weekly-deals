package ca.weeklydeals.app.data.remote.dto

import com.google.firebase.Timestamp

/**
 * `alerts/{alertId}` (design doc 3.3.3.d, 3.3.6). The document ID is
 * `sha256("alert:{survivorUid}:{clientAlertId}")`, computed by `sendDistressAlert`, so a retry
 * with the same client alert ID cannot create a second alert. Written only by Cloud Functions;
 * readable by the survivor, the recipients and admins. An alert sent without a location has
 * no latitude/longitude fields, which read here as 0.0.
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class AlertDto(
    var survivorUid: String = "",
    var latitude: Double = 0.0,
    var longitude: Double = 0.0,
    var accuracyMeters: Double = 0.0,
    /** One of [STATUS_ACTIVE], [STATUS_ACKNOWLEDGED], [STATUS_CANCELLED], [STATUS_RESOLVED]. */
    var status: String = STATUS_ACTIVE,
    var recipientUids: List<String> = emptyList(),
    /** Recipient uid to the time that recipient acknowledged the alert (#44). */
    var acknowledgements: Map<String, Timestamp> = emptyMap(),
    /** Token for the map link sent to recipients; the link expires 24 hours after the alert. */
    var mapLinkToken: String = "",
    var mapLinkExpiresAt: Timestamp = Timestamp(0, 0),
    var createdAt: Timestamp = Timestamp(0, 0),
    /**
     * [LOCATION_LAST_SHARED] when the server used the survivor's last shared position (12.3);
     * [LOCATION_LAST_KNOWN] when the phone sent its last known (cached) fix instead of a fresh one.
     */
    var locationSource: String? = null,
    /** When that position was taken; only set with [LOCATION_LAST_SHARED] or [LOCATION_LAST_KNOWN]. */
    var locationRecordedAt: Timestamp? = null,
    /** True when the survivor cancelled the alert as a false alarm (15.2). */
    var falseAlarm: Boolean = false,
    /** [VIA_SATELLITE_SIMULATED] when the simulated satellite channel also carried it (47.2). */
    var via: String? = null,
    /** The compact SOS's short plain-text message, such as "SOS"; only from that channel. */
    var shortMessage: String? = null,
) {
    companion object {
        const val STATUS_ACTIVE = "active"
        const val STATUS_ACKNOWLEDGED = "acknowledged"
        const val STATUS_CANCELLED = "cancelled"
        const val STATUS_RESOLVED = "resolved"
        const val LOCATION_LAST_SHARED = "last_shared"
        const val LOCATION_LAST_KNOWN = "last_known"
        const val VIA_SATELLITE_SIMULATED = "satellite_simulated"
    }
}
