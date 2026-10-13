package ca.weeklydeals.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.auth.AdminMfaRepository
import ca.weeklydeals.app.data.auth.AuthError
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.auth.MfaChallenge
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.auth.UnavailableAdminMfaRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the account forms show. [completed] is a one-time result the screen acts on, then clears. */
data class AuthFormState(
    val busy: Boolean = false,
    val message: FormMessage? = null,
    val completed: AuthCompletion? = null,
    /** Password accepted; the account needs its authenticator code to finish signing in. */
    val mfaPending: Boolean = false,
)

sealed interface AuthCompletion {
    /** The new account's [role]: the chosen account type, or trusted when an invite code was used. */
    data class AccountCreated(val role: Role) : AuthCompletion
    data class SignedIn(val role: Role) : AuthCompletion
}

/**
 * Drives the Create Account and Login forms and the cover app's signed-in status.
 * [mfa] finishes admin sign-ins that need a second factor (backlog 35.1).
 */
class AuthViewModel(
    private val manager: AuthManager,
    private val mfa: AdminMfaRepository = UnavailableAdminMfaRepository,
) : ViewModel() {

    // Held only in memory, never in saved state; cleared when the step ends or is abandoned.
    private var mfaChallenge: MfaChallenge? = null

    private val _state = MutableStateFlow(AuthFormState())
    val state: StateFlow<AuthFormState> = _state.asStateFlow()

    /** The raw auth state, for the admin gate (backlog 35.5). */
    val authState: StateFlow<AuthState> = manager.authState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AuthState.SignedOut)

    /** True while an account is signed in, including offline with an unreadable token. */
    val signedIn: StateFlow<Boolean> = manager.authState
        .map { it is AuthState.SignedIn || it is AuthState.RoleUnavailable }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /**
     * The Create Account form (design doc 3.3.1.b): a sign-up with the chosen [role] (survivor
     * by default), or a trusted sign-up redeeming [inviteCode] when it is not blank (#10).
     */
    fun createAccount(
        email: String,
        password: String,
        inviteCode: String? = null,
        role: Role = Role.SURVIVOR,
    ) = runOperation {
        val code = inviteCode?.takeIf { it.isNotBlank() }
        val accountRole = if (code == null) role else Role.TRUSTED
        when (val result = manager.signUp(email, password, accountRole, code)) {
            is AuthResult.Success -> _state.update { it.copy(completed = AuthCompletion.AccountCreated(result.value)) }
            is AuthResult.Failure -> showError(result.error)
        }
    }

    fun logIn(email: String, password: String) = runOperation {
        when (val result = manager.signIn(email, password)) {
            is AuthResult.Success -> _state.update { it.copy(completed = AuthCompletion.SignedIn(result.value)) }
            is AuthResult.Failure -> {
                val error = result.error
                if (error is AuthError.MfaRequired) {
                    mfaChallenge = error.challenge
                    _state.update { it.copy(mfaPending = true, message = null) }
                } else {
                    showError(error)
                }
            }
        }
    }

    /** Finishes a sign-in that needs a code from an authenticator app (backlog 35.1). */
    fun submitMfaCode(code: String) {
        val challenge = mfaChallenge ?: return
        val trimmed = code.trim()
        if (!isValidMfaCode(trimmed)) {
            _state.update { it.copy(message = FormMessage(AuthMessages.MFA_CODE_FORMAT)) }
            return
        }
        runOperation {
            when (val result = mfa.resolveSignIn(challenge, trimmed)) {
                is AuthResult.Success -> {
                    mfaChallenge = null
                    _state.update { it.copy(mfaPending = false, completed = AuthCompletion.SignedIn(result.value)) }
                }
                is AuthResult.Failure -> _state.update {
                    it.copy(message = FormMessage(AuthMessages.forMfaError(result.error)))
                }
            }
        }
    }

    /** Abandons the code step and returns to the email and password form. */
    fun cancelMfa() {
        mfaChallenge = null
        _state.update { it.copy(mfaPending = false, message = null) }
    }

    fun sendPasswordReset(email: String) = runOperation {
        val message = when (val result = manager.sendPasswordReset(email)) {
            is AuthResult.Success -> FormMessage(AuthMessages.RESET_SENT, isError = false)
            is AuthResult.Failure ->
                if (result.error == AuthError.InvalidEmail) FormMessage(AuthMessages.RESET_NEEDS_EMAIL)
                else FormMessage(AuthMessages.forError(result.error))
        }
        _state.update { it.copy(message = message) }
    }

    fun signOut() = manager.signOut()

    /** Called when the form is left or switched; also drops an unfinished code step. */
    fun clearMessage() {
        mfaChallenge = null
        _state.update { it.copy(message = null, mfaPending = false) }
    }

    fun completionHandled() = _state.update { it.copy(completed = null) }

    // Ignores taps while a request is running, so a double tap cannot submit twice.
    private fun runOperation(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    private fun showError(error: AuthError) =
        _state.update { it.copy(message = FormMessage(AuthMessages.forError(error))) }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L
        const val MFA_CODE_LENGTH = 6

        fun isValidMfaCode(code: String): Boolean = code.length == MFA_CODE_LENGTH && code.all { it in '0'..'9' }
    }
}
