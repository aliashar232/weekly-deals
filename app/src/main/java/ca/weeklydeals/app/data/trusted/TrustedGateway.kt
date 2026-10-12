package ca.weeklydeals.app.data.trusted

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
interface TrustedDashboardGateway {
    suspend fun loadSupportedPeople(): List<SupportedPerson>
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
