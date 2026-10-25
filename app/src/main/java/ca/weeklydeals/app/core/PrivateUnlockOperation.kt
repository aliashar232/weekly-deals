package ca.weeklydeals.app.core

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** A store that finishes opening after its request expires must be closed again. */
suspend fun runPrivateUnlock(
    isCurrent: () -> Boolean,
    unlock: suspend () -> Unit,
    lock: () -> Unit,
): Boolean {
    val caller = currentCoroutineContext()
    if (!caller.isActive || !isCurrent()) return false
    return withContext(NonCancellable) {
        var keepOpen = false
        try {
            // Opening can perform blocking database work. Even if navigation cancels the caller,
            // wait for it to finish so that cleanup cannot run before the store actually opens.
            unlock()
            keepOpen = caller.isActive && isCurrent()
            keepOpen
        } finally {
            if (!keepOpen) lock()
        }
    }
}
