package ca.weeklydeals.app.data.repository

import android.database.SQLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Deletes disappearing messages from the phone's encrypted store when their time is up
 * (backlog 18.3). The store can only be opened with the PIN, so nothing can be deleted while
 * the app is locked: an expired message stays encrypted until the next unlock, where
 * [sweepNow] deletes it before anything reads the database. While the store is open, [start]
 * deletes each message at its expiry, so it also disappears from an open chat.
 */
class MessageExpiry(
    /** The soonest expiry; must emit again whenever messages change (a Room `Flow` does). */
    private val nextExpiry: Flow<Long?>,
    /** Deletes what has expired at the given time; blocking. */
    private val deleteExpired: (now: Long) -> Int,
    private val clock: Clock = System::currentTimeMillis,
) {

    /** Deletes what has already expired. Blocking: call off the main thread. */
    fun sweepNow(): Int = deleteExpired(clock())

    /** Waits for each expiry in turn and deletes it, until the returned job is cancelled. */
    fun start(scope: CoroutineScope): Job = scope.launch {
        try {
            nextExpiry.collectLatest { next ->
                if (next == null) return@collectLatest
                delay((next - clock()).coerceAtLeast(0L))
                try {
                    // Deleting changes the table, so the flow emits the following expiry.
                    deleteExpired(clock())
                } catch (e: IllegalStateException) {
                    // lock() closed the database; the next unlock sweeps again.
                } catch (e: SQLException) {
                    // Same as above, raised by SQLCipher.
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: IllegalStateException) {
            // lock() cancels this job and then closes the database at once (Quick Exit). Room may
            // still be re-reading the next expiry at that moment and fail with "connection pool
            // has been closed"; uncaught, that crashed the whole app. The watcher simply stops,
            // and the next unlock sweeps again.
        } catch (e: SQLException) {
            // Same as above, raised by SQLCipher.
        }
    }
}
