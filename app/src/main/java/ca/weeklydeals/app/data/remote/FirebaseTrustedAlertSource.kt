package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.remote.dto.AlertDto
import ca.weeklydeals.app.data.trusted.AlertAcknowledgementResult
import ca.weeklydeals.app.data.trusted.TrustedAlert
import ca.weeklydeals.app.data.trusted.TrustedAlertGateway
import ca.weeklydeals.app.data.trusted.TrustedAlertStatus
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await

/** Recipient-scoped reads. Story 44.1 supplies [acknowledger] when its server endpoint exists. */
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
                    status, uid in dto.acknowledgements)
            }.sortedByDescending { it.createdAt }
    }

    override suspend fun acknowledgeAlert(alertId: String): AlertAcknowledgementResult {
        check(auth.currentUser != null) { "Sign in to acknowledge alerts." }
        require(alertId.isNotBlank() && '/' !in alertId)
        return acknowledger(alertId)
    }
}
