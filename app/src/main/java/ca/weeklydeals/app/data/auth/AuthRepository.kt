package ca.weeklydeals.app.data.auth

import kotlinx.coroutines.flow.Flow

/** Accounts and roles (design doc 3.2.4). Implementations never log credentials or emails. */
interface AuthRepository {
    /**
     * Creates the account and gives it [role]. Only survivor and trusted are self-service:
     * [Role.ADMIN] fails with [AuthError.PermissionDenied]. If the role cannot be set, the new
     * account is deleted so no account is left without a role.
     *
     * A non-blank [inviteCode] (#10) is only allowed with [Role.TRUSTED]: the account is then
     * created and paired with the inviting account in the same server step, or not at all.
     */
    suspend fun signUp(email: String, password: String, role: Role, inviteCode: String? = null): AuthResult<Role>

    /** Signs in and returns the account's role. */
    suspend fun signIn(email: String, password: String): AuthResult<Role>

    /** Succeeds whether or not an account exists for [email], so the app never reveals that. */
    suspend fun sendPasswordReset(email: String): AuthResult<Unit>

    /**
     * Checks [password] against the signed-in account (forgotten Privacy PIN, #42) and returns
     * its user ID. Fails with [AuthError.InvalidCredentials] when signed out or wrong. The default
     * always fails, so an implementation that cannot verify never allows a reset.
     */
    suspend fun verifyPassword(password: String): AuthResult<String> = AuthResult.Failure(AuthError.Unknown)

    fun signOut()

    /** The role in the current ID token, or null if signed out, without a role, or unreadable. */
    suspend fun currentRole(): Role?

    val authState: Flow<AuthState>
}
