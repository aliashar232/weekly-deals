package ca.weeklydeals.app.data.auth

import kotlinx.coroutines.flow.Flow

/**
 * What ViewModels use for accounts (design doc 3.3.2). Checks input on the device first,
 * so obviously invalid input never reaches the network, then delegates to [AuthRepository].
 */
class AuthManager(private val repository: AuthRepository) {

    val authState: Flow<AuthState> get() = repository.authState

    suspend fun signUp(email: String, password: String, role: Role): AuthResult<Role> {
        val trimmed = email.trim()
        return when {
            !isValidEmail(trimmed) -> AuthResult.Failure(AuthError.InvalidEmail)
            !isValidPassword(password) -> AuthResult.Failure(AuthError.WeakPassword)
            else -> repository.signUp(trimmed, password, role)
        }
    }

    // No length rule here: existing accounts (such as admins) may follow other rules.
    suspend fun signIn(email: String, password: String): AuthResult<Role> {
        val trimmed = email.trim()
        return when {
            !isValidEmail(trimmed) -> AuthResult.Failure(AuthError.InvalidEmail)
            password.isEmpty() -> AuthResult.Failure(AuthError.InvalidCredentials)
            else -> repository.signIn(trimmed, password)
        }
    }

    suspend fun sendPasswordReset(email: String): AuthResult<Unit> {
        val trimmed = email.trim()
        if (!isValidEmail(trimmed)) return AuthResult.Failure(AuthError.InvalidEmail)
        return repository.sendPasswordReset(trimmed)
    }

    fun signOut() = repository.signOut()

    suspend fun currentRole(): Role? = repository.currentRole()

    companion object {
        const val MIN_PASSWORD_LENGTH = 8
        const val PIN_LENGTH = 6
        private const val MAX_EMAIL_LENGTH = 254

        private val EMAIL = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}$")

        /** Plain email format check; surrounding spaces are ignored. */
        fun isValidEmail(email: String): Boolean {
            val trimmed = email.trim()
            return trimmed.length <= MAX_EMAIL_LENGTH && EMAIL.matches(trimmed)
        }

        fun isValidPassword(password: String): Boolean = password.length >= MIN_PASSWORD_LENGTH

        /** Exactly six ASCII digits (design doc 3.2.3). */
        fun isValidPin(pin: String): Boolean = pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }
    }
}
