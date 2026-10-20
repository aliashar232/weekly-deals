package ca.weeklydeals.app.data.outbox

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import ca.weeklydeals.app.data.outbox.dao.OutboxDao
import ca.weeklydeals.app.data.outbox.entity.OutboxItem
import kotlinx.coroutines.CancellationException

/**
 * Drains the outbox (design doc 3.3.4): every due item goes through [sender].
 *
 * - [SendResult.Ok] deletes the item.
 * - [SendResult.Retry] or a thrown exception keeps it and pushes
 *   `nextAttemptAt` out by [backoffMillis].
 * - [SendResult.Rejected] marks it FAILED; it is kept, never silently deleted.
 *
 * An alert that cannot be delivered must stay queued, because the
 * recipient's safety depends on it. So while PENDING items remain after a
 * pass the worker books one more run, through [rescheduleAfter], for when the
 * earliest of them is due. It runs behind the same network constraint set by
 * [OutboxScheduler], so queued items go out once the phone reconnects. Only an
 * unexpected failure of the outbox itself falls back to WorkManager's backoff.
 *
 * The worker never holds a key: [dbProvider] hands it the DAO of the
 * already-open [OutboxDatabase] owned by `AppContainer`, and is only called
 * inside [doWork]. WorkManager's default factory can only call a
 * `(Context, WorkerParameters)` constructor, so `AppContainer` must register
 * [Factory] through `Configuration.Provider`.
 */
class OutboxWorker(
    context: Context,
    params: WorkerParameters,
    private val dbProvider: () -> OutboxDao,
    private val sender: OutboxSender,
    private val rescheduleAfter: (delayMillis: Long) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result =
        try {
            val dao = dbProvider()
            val now = clock()
            drain(dao, now)
            dao.nextDueAt()?.let { dueAt -> rescheduleAfter((dueAt - now).coerceAtLeast(0L)) }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.retry()
        }

    /**
     * Sends every item due at [now]. Retried items move past [now], and sent or
     * rejected items leave the PENDING set, so the loop always ends.
     */
    private suspend fun drain(dao: OutboxDao, now: Long) {
        while (true) {
            val batch = dao.nextBatch(now)
            if (batch.isEmpty()) return
            for (item in batch) {
                when (attempt(item)) {
                    SendResult.Ok -> dao.delete(item.clientId)
                    SendResult.Retry -> {
                        val attempts = item.attempts + 1
                        dao.reschedule(item.clientId, attempts, now + backoffMillis(attempts))
                    }
                    SendResult.Rejected -> dao.markFailed(item.clientId)
                }
            }
        }
    }

    /** A sender crash counts as a transient failure; cancellation still propagates. */
    private suspend fun attempt(item: OutboxItem): SendResult =
        try {
            sender.send(item)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SendResult.Retry
        }

    /** Builds [OutboxWorker] with its dependencies; returns null for any other worker class. */
    class Factory(
        private val dbProvider: () -> OutboxDao,
        private val sender: OutboxSender,
        private val rescheduleAfter: (delayMillis: Long) -> Unit,
    ) : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters,
        ): ListenableWorker? =
            if (workerClassName == OutboxWorker::class.java.name) {
                OutboxWorker(appContext, workerParameters, dbProvider, sender, rescheduleAfter)
            } else {
                null
            }
    }

    companion object {
        const val BASE_BACKOFF_MS = 30_000L
        const val MAX_BACKOFF_MS = 3_600_000L

        /**
         * Delay before retry number [attempts] (1-based): 30 s, 60 s, 120 s, ...
         * capped at 1 h. The shift is clamped so a huge attempt count cannot
         * wrap around to a short delay.
         */
        fun backoffMillis(attempts: Int): Long {
            val shift = (attempts - 1).coerceIn(0, 7) // 30 s shl 7 already exceeds 1 h
            return minOf(BASE_BACKOFF_MS shl shift, MAX_BACKOFF_MS)
        }
    }
}
