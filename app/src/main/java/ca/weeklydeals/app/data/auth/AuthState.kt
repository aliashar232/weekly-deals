package ca.weeklydeals.app.data.auth

sealed interface AuthState {
    data object SignedOut : AuthState

    data class SignedIn(val uid: String, val role: Role) : AuthState

    /**
     * Signed in, but the token has no role claim. Seen briefly during sign-up; otherwise
     * the account is incomplete and the app should sign out rather than guess a role.
     */
    data class MissingRole(val uid: String) : AuthState

    /**
     * Signed in, but the token could not be read, e.g. offline with an expired token.
     * Signed-in survivors must keep working offline (design doc 3.1.1), so do not sign out.
     */
    data class RoleUnavailable(val uid: String) : AuthState
}
