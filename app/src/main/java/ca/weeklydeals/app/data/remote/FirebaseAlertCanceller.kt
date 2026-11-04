package ca.weeklydeals.app.data.remote

import android.util.Log
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.data.location.AlertCanceller
import ca.weeklydeals.app.data.location.OpenAlert
import ca.weeklydeals.app.data.remote.dto.AlertDto
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * [AlertCanceller] over Firestore and the `cancelAlert` callable (15.2). The rules let a survivor
 * read the alerts they sent; only the server may change one.
 */
class FirebaseAlertCanceller(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val invoker: CallableInvoker,
) : AlertCanceller {

    override suspend fun openAlerts(): List<OpenAlert> {
        val uid = auth.currentUser?.uid ?: error("Sign in to view alerts.")
        return firestore.collection(FirestorePaths.ALERTS).whereEqualTo("survivorUid", uid)
            .get(Source.SERVER).await().documents.mapNotNull { document ->
                val dto = document.toObject(AlertDto::class.java) ?: return@mapNotNull null
                if (dto.status != AlertDto.STATUS_ACTIVE && dto.status != AlertDto.STATUS_ACKNOWLEDGED) return@mapNotNull null
                OpenAlert(document.id, dto.createdAt.toDate().time)
            }.sortedByDescending { it.createdAt }
    }

    override suspend fun cancel(alertId: String): Boolean = try {
        invoker.call(CloudFunctions.CANCEL_ALERT, mapOf("alertId" to alertId))
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (BuildConfig.DEBUG) Log.w(TAG, "cancelAlert failed: ${e::class.simpleName}")
        false
    }

    private companion object {
        const val TAG = "AlertCanceller"
    }
}
