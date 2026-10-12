package ca.weeklydeals.app.data.auth

sealed interface AuthState {
    data object SignedOut : AuthState

    data class SignedIn(val uid: String, val role: Role) : AuthState

    /**
     * Signed in, but the account has no recognized role document or legacy role claim.
     */
    data class MissingRole(val uid: String) : AuthState

    /**
     * Signed in, but the token could not be read, e.g. offline with an expired token.
     * Signed-in survivors must keep working offline (design doc 3.1.1), so do not sign out.
     */
    data class RoleUnavailable(val uid: String) : AuthState
}
