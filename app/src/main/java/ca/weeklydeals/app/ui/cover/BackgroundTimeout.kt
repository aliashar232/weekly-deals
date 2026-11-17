package ca.weeklydeals.app.ui.cover

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs [onTimeout] once the app has stayed in the background for [timeoutMs] (backlog #55,
 * option B). Coming back sooner cancels it, so a quick switch to read a sign-in code keeps the
 * Amazon session.
 */
internal class BackgroundTimeout(
    private val scope: CoroutineScope,
    private val timeoutMs: Long = CHECKOUT_BACKGROUND_LIMIT_MS,
    private val onTimeout: () -> Unit,
) {
    private var pending: Job? = null

    fun onBackground() {
        pending?.cancel()
        pending = scope.launch {
            delay(timeoutMs)
            onTimeout()
        }
    }

    fun onForeground() {
        pending?.cancel()
        pending = null
    }

    companion object {
        const val CHECKOUT_BACKGROUND_LIMIT_MS = 2 * 60_000L
    }
}
