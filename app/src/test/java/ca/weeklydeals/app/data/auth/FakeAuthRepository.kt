package ca.weeklydeals.app.data.auth

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * In-memory [AuthRepository] for ViewModel tests. Set the next results, then check
 * [calls]. Successful sign-up and sign-in update [state] like the real repository.
 */
class FakeAuthRepository : AuthRepository {

    sealed interface Call {
        data class SignUp(val email: String, val password: String, val role: Role, val inviteCode: String? = null) : Call
        data class SignIn(val email: String, val password: String) : Call
        data class SendPasswordReset(val email: String) : Call
        data class VerifyPassword(val password: String) : Call
        data object SignOut : Call
    }

    val calls = mutableListOf<Call>()
    val state = MutableStateFlow<AuthState>(AuthState.SignedOut)

    /** Null means succeed with the requested role. */
    var signUpResult: AuthResult<Role>? = null
    var signInResult: AuthResult<Role> = AuthResult.Success(Role.SURVIVOR)
    var passwordResetResult: AuthResult<Unit> = AuthResult.Success(Unit)
    var verifyPasswordResult: AuthResult<String> = AuthResult.Success(FAKE_UID)

    /** When set, sign-up and sign-in wait for it, so tests can observe the busy state. */
    var pause: CompletableDeferred<Unit>? = null

    override suspend fun signUp(email: String, password: String, role: Role, inviteCode: String?): AuthResult<Role> {
        calls += Call.SignUp(email, password, role, inviteCode)
        pause?.await()
        val result = signUpResult ?: AuthResult.Success(role)
        if (result is AuthResult.Success) state.value = AuthState.SignedIn(FAKE_UID, result.value)
        return result
    }

    override suspend fun signIn(email: String, password: String): AuthResult<Role> {
        calls += Call.SignIn(email, password)
        pause?.await()
        val result = signInResult
        if (result is AuthResult.Success) state.value = AuthState.SignedIn(FAKE_UID, result.value)
        return result
    }

    override suspend fun sendPasswordReset(email: String): AuthResult<Unit> {
        calls += Call.SendPasswordReset(email)
        return passwordResetResult
    }

    override suspend fun verifyPassword(password: String): AuthResult<String> {
        calls += Call.VerifyPassword(password)
        return verifyPasswordResult
    }

    override fun signOut() {
        calls += Call.SignOut
        state.value = AuthState.SignedOut
    }

    override suspend fun currentRole(): Role? = (state.value as? AuthState.SignedIn)?.role

    override val authState = state

    companion object {
        const val FAKE_UID = "fake-uid"
    }
}
