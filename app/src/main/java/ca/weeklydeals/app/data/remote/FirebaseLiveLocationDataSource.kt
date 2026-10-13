package ca.weeklydeals.app.data.remote

import android.util.Log
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.data.location.DistressAlertSender
import ca.weeklydeals.app.data.location.LiveLocationPublisher
import ca.weeklydeals.app.data.location.LocationReading
import com.google.firebase.functions.FirebaseFunctions
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Calls one Cloud Function and returns its `data`; a seam so the callers can be tested without Firebase. */
fun interface CallableInvoker {
    suspend fun call(name: String, data: Map<String, Any?>?): Any?
}

/**
 * [CallableInvoker] backed by Firebase Functions in the app's region. Calls give up after
 * [TIMEOUT_SECONDS] instead of the SDK's ~70 s default, so a flaky network fails fast and the
 * screen falls back to the local cache.
 */
class FirebaseCallableInvoker(private val functions: FirebaseFunctions) : CallableInvoker {
    override suspend fun call(name: String, data: Map<String, Any?>?): Any? =
        functions.getHttpsCallable(name).withTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).call(data).await().data

    private companion object {
        const val TIMEOUT_SECONDS = 15L
    }
}

/**
 * Shares the survivor's location (backlog 3.4) and starts distress alerts (35.6 demo) through
 * Cloud Functions. Clients cannot write `liveLocations` or `alerts` directly: the server checks
 * the caller is a survivor and sets the viewers from their accepted pairings, so a tampered app
 * cannot share a location with arbitrary accounts.
 *
 * Every failure returns false rather than throwing. The fix is already in the encrypted local
 * cache by the time it is published, so offline the screen keeps working from that cache. Nothing
 * retries automatically: the next "Update my location" while online shares the newest fix.
 * Coordinates are never logged.
 */
class FirebaseLiveLocationDataSource(private val invoker: CallableInvoker) : LiveLocationPublisher, DistressAlertSender {

    override suspend fun publish(reading: LocationReading): Boolean = attempt(CloudFunctions.UPDATE_LIVE_LOCATION) {
        invoker.call(CloudFunctions.UPDATE_LIVE_LOCATION, reading.toPayload())
    }

    override suspend fun stopSharing(): Boolean = attempt(CloudFunctions.STOP_LIVE_LOCATION) {
        invoker.call(CloudFunctions.STOP_LIVE_LOCATION, null)
    }

    override suspend fun send(clientAlertId: String, reading: LocationReading?): Boolean =
        attempt(CloudFunctions.SEND_DISTRESS_ALERT) {
            invoker.call(
                CloudFunctions.SEND_DISTRESS_ALERT,
                mapOf("clientAlertId" to clientAlertId) + reading?.toPayload().orEmpty(),
            )
        }

    private suspend fun attempt(operation: String, block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (BuildConfig.DEBUG) Log.w(TAG, "$operation failed: ${e::class.simpleName}")
        false
    }

    private fun LocationReading.toPayload(): Map<String, Any?> = mapOf(
        "latitude" to latitude,
        "longitude" to longitude,
        "accuracyMeters" to accuracyMeters,
    )

    private companion object {
        const val TAG = "LiveLocation"
    }
}
