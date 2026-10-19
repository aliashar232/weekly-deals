package ca.weeklydeals.app.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Returns the survivor's real app to the cover after [timeoutMillis] with no touch or typing
 * (backlog #14). Backgrounding and screen-off already exit at once (design doc 3.2.5.a.vi); this
 * covers a phone left open on a private screen. [onTimeout] takes the same path as Quick Exit, so
 * the encrypted storage is locked too (3.3.4).
 *
 * Every call must come from the [scope]'s thread (the main thread in the app).
 */
class AutoLock(
    private val scope: CoroutineScope,
    private val timeoutMillis: Long = TIMEOUT_MILLIS,
) {
    private var onTimeout: (() -> Unit)? = null
    private var countdown: Job? = null

    /** Arms the lock and starts the countdown; [onTimeout] runs at most once per arming. */
    fun start(onTimeout: () -> Unit) {
        this.onTimeout = onTimeout
        restart()
    }

    /** Touch or typing: starts the countdown again. Does nothing while the lock is not armed. */
    fun touch() {
        if (onTimeout != null) restart()
    }

    fun stop() {
        onTimeout = null
        countdown?.cancel()
        countdown = null
    }

    private fun restart() {
        countdown?.cancel()
        countdown = scope.launch {
            delay(timeoutMillis)
            val exit = onTimeout
            stop()
            exit?.invoke()
        }
    }

    companion object {
        const val TIMEOUT_MILLIS = 60_000L
    }
}
