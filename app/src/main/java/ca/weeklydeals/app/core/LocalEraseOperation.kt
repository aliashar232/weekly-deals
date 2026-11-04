package ca.weeklydeals.app.core

import kotlinx.coroutines.CancellationException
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

/**
 * Erase my data: the cloud (13.3) first, because that needs the signed-in account the phone wipe
 * (13.2) signs out, then the phone. Safety first: a failed cloud erase (offline, timeout, error)
 * never stops the phone wipe; [onCloudResult] gets false so the user can be told. Returns the
 * phone wipe's result.
 */
suspend fun eraseCloudThenLocal(
    eraseCloud: suspend () -> Boolean,
    eraseLocal: suspend () -> Boolean,
    onCloudResult: (Boolean) -> Unit,
): Boolean {
    val cloudErased = try {
        eraseCloud()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
    onCloudResult(cloudErased)
    return eraseLocal()
}
