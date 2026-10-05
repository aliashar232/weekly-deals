package ca.weeklydeals.app.data.outbox

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

/** Starts [OutboxWorker] once the device has a network connection. */
class OutboxScheduler(private val context: Context) {

    /**
     * Queues a drain of the outbox. Uses [ExistingWorkPolicy.KEEP] on the
     * unique name [WORK_NAME]: if a drain is already queued or running it
     * will pick up the new item anyway, so a burst of alerts cannot pile up
     * duplicate workers.
     */
    fun enqueue() {
        val request = OneTimeWorkRequestBuilder<OutboxWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    companion object {
        const val WORK_NAME = "outbox"
    }
}
