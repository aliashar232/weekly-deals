package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.remote.dto.AlertDto
import ca.weeklydeals.app.data.trusted.AlertAcknowledgementResult
import ca.weeklydeals.app.data.trusted.TrustedAlert
import ca.weeklydeals.app.data.trusted.TrustedAlertGateway
import ca.weeklydeals.app.data.trusted.TrustedAlertLocation
import ca.weeklydeals.app.data.trusted.TrustedAlertStatus
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await

/**
 * Recipient-scoped reads. [acknowledger] is [callableAlertAcknowledger] when Cloud Functions are
 * available; without them acknowledging reports Unavailable.
 */
class FirebaseTrustedAlertSource(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val acknowledger: suspend (String) -> AlertAcknowledgementResult = {
        AlertAcknowledgementResult.Unavailable
    },
) : TrustedAlertGateway {
    override suspend fun loadAlerts(): List<TrustedAlert> {
        val uid = auth.currentUser?.uid ?: error("Sign in to view alerts.")
        return firestore.collection("alerts").whereArrayContains("recipientUids", uid)
            .get(Source.SERVER).await().documents.mapNotNull { document ->
                val dto = document.toObject(AlertDto::class.java) ?: return@mapNotNull null
                val status = when (dto.status) {
                    AlertDto.STATUS_ACTIVE -> TrustedAlertStatus.ACTIVE
                    AlertDto.STATUS_ACKNOWLEDGED -> TrustedAlertStatus.ACKNOWLEDGED
                    AlertDto.STATUS_CANCELLED -> TrustedAlertStatus.CANCELLED
                    AlertDto.STATUS_RESOLVED -> TrustedAlertStatus.RESOLVED
                    else -> return@mapNotNull null
                }
                if (dto.survivorUid.isBlank()) return@mapNotNull null
                TrustedAlert(document.id, dto.survivorUid, dto.createdAt.toDate().time,
                    status, uid in dto.acknowledgements, dto.location(), dto.falseAlarm,
                    viaSimulatedSatellite = dto.via == AlertDto.VIA_SATELLITE_SIMULATED,
                    shortMessage = dto.shortMessage?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_SHORT_MESSAGE))
            }.sortedByDescending { it.createdAt }
    }

    override suspend fun acknowledgeAlert(alertId: String): AlertAcknowledgementResult {
        check(auth.currentUser != null) { "Sign in to acknowledge alerts." }
        require(alertId.isNotBlank() && '/' !in alertId)
        return acknowledger(alertId)
    }
}

/**
 * Acknowledges through the `acknowledgeAlert` callable (44.1/45.2): the server records the time,
 * stops escalating to further contacts and tells the survivor. A failure is thrown, so the screen
 * shows an error rather than a false "acknowledged".
 */
fun callableAlertAcknowledger(invoker: CallableInvoker): suspend (String) -> AlertAcknowledgementResult = { alertId ->
    invoker.call(CloudFunctions.ACKNOWLEDGE_ALERT, mapOf("alertId" to alertId))
    AlertAcknowledgementResult.Acknowledged
}

/** The server allows 100 characters; anything longer is cut rather than trusted. */
private const val MAX_SHORT_MESSAGE = 100

/**
 * The alert's position, or null when it has none. Firestore leaves latitude and longitude out of an
 * alert sent without a location, which reads as 0.0 here; the admin dashboard uses the same rule.
 */
private fun AlertDto.location(): TrustedAlertLocation? {
    if (latitude == 0.0 && longitude == 0.0) return null
    val lastShared = locationSource == AlertDto.LOCATION_LAST_SHARED
    return TrustedAlertLocation(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = accuracyMeters,
        lastShared = lastShared,
        recordedAt = if (lastShared) locationRecordedAt?.toDate()?.time else null,
    )
}
