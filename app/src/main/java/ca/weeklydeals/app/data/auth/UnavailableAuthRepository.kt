package ca.weeklydeals.app.data.auth

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Used when Firebase is not configured or failed to start. Every call fails like an
 * outage, so the cover app keeps working and nothing hints at a hidden app (design doc 3.1.1).
 */
object UnavailableAuthRepository : AuthRepository {
    private val unavailable = AuthResult.Failure(AuthError.Network)

    override suspend fun signUp(email: String, password: String, role: Role, inviteCode: String?): AuthResult<Role> =
        unavailable
    override suspend fun signIn(email: String, password: String): AuthResult<Role> = unavailable
    override suspend fun sendPasswordReset(email: String): AuthResult<Unit> = unavailable
    override suspend fun verifyPassword(password: String): AuthResult<String> = unavailable
    override fun signOut() = Unit
    override suspend fun currentRole(): Role? = null
    override val authState: Flow<AuthState> = flowOf(AuthState.SignedOut)
}
