package ca.weeklydeals.app.core

import android.content.Context
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.AuthRepository
import ca.weeklydeals.app.data.auth.FirebaseAuthRepository
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.data.firebase.FirebaseSetup

/**
 * Manual dependency injection: creates app-wide objects on first use. If Firebase is not
 * configured or fails to start, accounts are simply unavailable and the cover app works
 * as usual. Tests construct classes directly with fakes.
 */
class AppContainer(private val context: Context) {

    private val authRepository: AuthRepository by lazy {
        FirebaseSetup.connect(context)
            ?.let { FirebaseAuthRepository(it.auth, it.functions) }
            ?: UnavailableAuthRepository
    }

    val authManager: AuthManager by lazy { AuthManager(authRepository) }
}
