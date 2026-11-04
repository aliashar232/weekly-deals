package ca.weeklydeals.app.data.remote

import android.util.Log
import ca.weeklydeals.app.BuildConfig
import kotlinx.coroutines.CancellationException

/** Deletes the signed-in survivor's cloud data (backlog 13.3); a seam so the erase flow can be tested. */
fun interface CloudDataEraser {
    /** True when the cloud data is gone, or there was no signed-in account to erase. Never throws. */
    suspend fun erase(): Boolean
}

/**
 * Calls the `eraseMyCloudData` Cloud Function, which deletes the survivor's Firestore and Storage
 * data and keeps alerts, the audit log and support-case records as evidence (see functions/src/erase.ts).
 * It must run before the phone wipe, which signs the account out. The Firebase account itself is
 * kept (`deleteAccount: false`), so a survivor whose erase failed offline can sign in and repeat it.
 *
 * Every failure, including offline and the invoker's timeout, returns false rather than throwing:
 * the phone wipe must never wait on the network. Nothing is logged except the error type.
 */
class FirebaseCloudDataEraser(
    private val invoker: CallableInvoker,
    private val isSignedIn: () -> Boolean,
) : CloudDataEraser {

    override suspend fun erase(): Boolean {
        // Signed out there is no account to erase for, and the callable would only be refused.
        if (!isSignedIn()) return true
        return try {
            invoker.call(CloudFunctions.ERASE_MY_CLOUD_DATA, mapOf("deleteAccount" to false))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) Log.w(TAG, "Cloud erase failed: ${e::class.simpleName}")
            false
        }
    }

    private companion object {
        const val TAG = "CloudErase"
    }
}
