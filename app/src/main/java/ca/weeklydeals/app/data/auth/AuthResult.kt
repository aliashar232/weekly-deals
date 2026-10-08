package ca.weeklydeals.app.data.auth

/** Outcome of an auth operation, with a typed error so callers can handle every case. */
sealed interface AuthResult<out T> {
    data class Success<out T>(val value: T) : AuthResult<T>
    data class Failure(val error: AuthError) : AuthResult<Nothing>
}
