package ca.weeklydeals.app.data.outbox

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Runs [OutboxWorker] whenever the device has a network connection (design doc 3.3.5).
 * WorkManager persists the job, so it survives Exit, the app being killed and a reboot.
 */
class OutboxScheduler(private val context: Context) {

    /**
     * Drains the outbox as soon as there is a connection. Uses [ExistingWorkPolicy.REPLACE]: a
     * new item, an SOS above all, must not wait behind a drain that is sleeping until an older
     * item's retry time. Replacing a drain that is mid-send is safe, because every send is
     * idempotent on the item's client ID.
     */
    fun enqueue() {
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request(0L))
    }

    /**
     * Called by [OutboxWorker] itself when items are still waiting: one more drain once the
     * earliest is due, after the current run ends ([ExistingWorkPolicy.APPEND_OR_REPLACE]).
     * The retry times come from [OutboxWorker.backoffMillis], not WorkManager's own backoff.
     */
    fun enqueueRetry(delayMillis: Long) {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request(delayMillis))
    }

    /** Data Erase (13.2): stops any pending or running drain before the outbox is deleted. */
    fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    private fun request(delayMillis: Long): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<OutboxWorker>()
            .setInitialDelay(delayMillis.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()

    companion object {
        const val WORK_NAME = "outbox"
    }
}
