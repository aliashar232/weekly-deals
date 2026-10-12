package ca.weeklydeals.app.data.notifications

import ca.weeklydeals.app.data.auth.AuthState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull

/**
 * Keeps this device's push token registered to whoever is signed in (#7 task 7.1):
 * saved on sign-in, invalidated on sign-out or when another account signs in, so one
 * account's messages never reach a device after it has left.
 *
 * Failures are swallowed: notifications are a convenience, and an outage must never
 * disturb the cover app. The next sign-in or app start tries again.
 */
class PushRegistration(private val tokens: PushTokenRepository) {

    @Volatile
    private var currentUid: String? = null

    /** Follows [authState] until the collecting coroutine is cancelled. */
    suspend fun follow(authState: Flow<AuthState>) {
        authState
            .mapNotNull { state ->
                when (state) {
                    is AuthState.SignedIn -> state.uid
                    AuthState.SignedOut -> SIGNED_OUT
                    // No readable role yet, or offline: keep whatever is registered.
                    is AuthState.MissingRole, is AuthState.RoleUnavailable -> null
                }
            }
            .distinctUntilChanged()
            .collect { uid ->
                val previous = currentUid
                currentUid = uid.takeIf { it != SIGNED_OUT }
                if (previous != null) bestEffort { tokens.forget() }
                currentUid?.let { signedIn -> bestEffort { tokens.save(signedIn, tokens.currentToken()) } }
            }
    }

    /** FCM rotated the token; store the new one if someone is signed in. */
    suspend fun onNewToken(token: String) {
        val uid = currentUid ?: return
        bestEffort { tokens.save(uid, token) }
    }

    private suspend fun bestEffort(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Offline or Firebase unavailable; never log the token or the account.
        }
    }

    private companion object {
        const val SIGNED_OUT = ""
    }
}
