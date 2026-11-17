package ca.weeklydeals.app.data.trusted

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * A survivor this trusted account is paired with (#10, design doc 3.2.5.b). The server holds no
 * survivor name, so the dashboard labels people by [partnerUid]'s last four characters.
 *
 * [lastSeenAt] is the last time the survivor unlocked their private space, in UTC epoch millis,
 * or null when the survivor has not turned on last-seen sharing (it is off by default).
 * [sharedFields] are only the profile fields the survivor chose to share (#31), keyed by
 * `situationSummary`, `documentsToGather`, `medicalInfo`.
 */
data class SupportedPerson(
    val pairingId: String,
    val conversationId: String,
    val partnerUid: String,
    val lastSeenAt: Long?,
    val sharedFields: Map<String, String>,
)

/** Everything the trusted-person dashboard reads from the server. */
interface TrustedDashboardGateway : TrustedAlertGateway {
    suspend fun loadSupportedPeople(): List<SupportedPerson>

    /**
     * The survivor's live location while they share it with this account (#57, design doc
     * 3.2.5.b). Emits null whenever it is not shared with us: never started, this account removed
     * from the viewers, or sharing stopped (the document is deleted, 3.3.3.e). Never fails.
     */
    fun observeLiveLocation(survivorUid: String): Flow<TrustedLiveLocation?> = flowOf(null)
}

/** A position from `liveLocations/{survivorUid}`; [updatedAt] is UTC epoch millis. */
data class TrustedLiveLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
    val updatedAt: Long,
)

enum class TrustedAlertStatus { ACTIVE, ACKNOWLEDGED, CANCELLED, RESOLVED }

data class TrustedAlert(
    val id: String,
    val survivorUid: String,
    val createdAt: Long,
    val status: TrustedAlertStatus,
    val acknowledgedByMe: Boolean,
    /** Where the survivor was, or null when the alert came without a location (12.3). */
    val location: TrustedAlertLocation? = null,
    /** The survivor cancelled it as a false alarm (15.2). */
    val falseAlarm: Boolean = false,
    /**
     * The SIMULATED satellite channel carried it (47.2): there is no real satellite link, and the
     * card says so.
     */
    val viaSimulatedSatellite: Boolean = false,
    /** The short message from the compact satellite SOS, such as "SOS", or null. */
    val shortMessage: String? = null,
)

data class TrustedAlertLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
    /** True when the phone had no fix and the survivor's last shared position was used. */
    val lastShared: Boolean,
    /** When that last shared or last known position was taken (epoch ms); null for a fresh fix. */
    val recordedAt: Long?,
    /** True when the phone had no fresh fix and sent its last known one (design doc 3.1.1). */
    val lastKnown: Boolean = false,
)

sealed interface AlertAcknowledgementResult {
    data object Acknowledged : AlertAcknowledgementResult
    /** The server endpoint for story 44.1 has not been connected yet. */
    data object Unavailable : AlertAcknowledgementResult
}

/** Only a successful server response may mark an alert as acknowledged. */
interface TrustedAlertGateway {
    suspend fun loadAlerts(): List<TrustedAlert> = emptyList()
    suspend fun acknowledgeAlert(alertId: String): AlertAcknowledgementResult =
        AlertAcknowledgementResult.Unavailable
}

/**
 * The survivor's last-seen sharing. Off by default ("nothing shared by default"); while off the
 * server keeps no last-seen time at all.
 */
interface LastSeenSharingGateway {
    suspend fun isEnabled(): Boolean

    suspend fun setEnabled(enabled: Boolean)

    /** Called after each successful unlock; the server ignores it while sharing is off. */
    suspend fun recordUnlock()
}
