package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.trusted.SupportedPerson
import ca.weeklydeals.app.data.trusted.TrustedDashboardGateway
import ca.weeklydeals.app.data.trusted.TrustedAlertGateway
import ca.weeklydeals.app.data.trusted.AlertAcknowledgementResult
import ca.weeklydeals.app.data.trusted.TrustedLiveLocation
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Trusted-person dashboard (#10, #31.3, design doc 3.2.5.b): each paired survivor with their
 * last-seen time (null unless they turned sharing on) and only the profile fields they chose to
 * share. Both lists come from callables that check the pairing on the server. The live location
 * (#57) is read straight from Firestore, where Security Rules allow only the chosen viewers.
 */
class FirebaseTrustedDashboardSource(
    private val pairing: FirebasePairingDataSource,
    private val profileSharing: ProfileSharing,
    private val alerts: TrustedAlertGateway? = null,
    private val liveLocations: FirebaseTrustedLiveLocationSource? = null,
) : TrustedDashboardGateway {

    override fun observeLiveLocation(survivorUid: String): Flow<TrustedLiveLocation?> =
        liveLocations?.observe(survivorUid) ?: flowOf(null)

    override suspend fun loadAlerts() = alerts?.loadAlerts().orEmpty()

    override suspend fun acknowledgeAlert(alertId: String): AlertAcknowledgementResult =
        alerts?.acknowledgeAlert(alertId) ?: AlertAcknowledgementResult.Unavailable

    override suspend fun loadSupportedPeople(): List<SupportedPerson> = coroutineScope {
        val pairings = async { pairing.listPairings() }
        val shared = async { profileSharing.loadShared() }
        val fieldsByOwner = shared.await().associate { it.ownerUid to it.fields }
        pairings.await().map { pair ->
            SupportedPerson(
                pairingId = pair.pairingId,
                conversationId = pair.conversationId,
                partnerUid = pair.partnerUid,
                lastSeenAt = pair.partnerLastSeenAt,
                sharedFields = fieldsByOwner[pair.partnerUid].orEmpty(),
            )
        }
    }
}
