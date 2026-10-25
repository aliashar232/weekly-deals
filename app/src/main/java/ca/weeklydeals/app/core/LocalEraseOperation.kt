package ca.weeklydeals.app.core

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Completion belongs to app navigation, so leaving the settings page cannot hide it. */
suspend fun runLocalErase(erase: suspend () -> Boolean, onCompleted: (Boolean) -> Unit): Boolean {
    var success = false
    try {
        return erase().also { success = it }
    } finally {
        withContext(NonCancellable) { onCompleted(success) }
    }
}
