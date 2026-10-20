package ca.weeklydeals.app.data.auth

import kotlinx.coroutines.flow.Flow

/**
 * What ViewModels use for accounts (design doc 3.3.2). Checks input on the device first,
 * so obviously invalid input never reaches the network, then delegates to [AuthRepository].
 */
class AuthManager(private val repository: AuthRepository) {

    val authState: Flow<AuthState> get() = repository.authState

    /**
     * A non-blank [inviteCode] (#10) is normalised with [normalizeInviteCode], must match
     * [isValidInviteCode] and is only accepted with [Role.TRUSTED]. Trusted sign-up requires one.
     */
    suspend fun signUp(email: String, password: String, role: Role, inviteCode: String? = null): AuthResult<Role> {
        val trimmed = email.trim()
        val code = inviteCode?.let { normalizeInviteCode(it) }?.takeIf { it.isNotEmpty() }
        return when {
            !isValidEmail(trimmed) -> AuthResult.Failure(AuthError.InvalidEmail)
            !isValidPassword(password) -> AuthResult.Failure(AuthError.WeakPassword)
            role == Role.TRUSTED && code == null -> AuthResult.Failure(AuthError.InviteRequired)
            code != null && role != Role.TRUSTED -> AuthResult.Failure(AuthError.PermissionDenied)
            code != null && !isValidInviteCode(code) -> AuthResult.Failure(AuthError.InvalidInvite)
            else -> repository.signUp(trimmed, password, role, code)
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

    /** The signed-in account's user ID when [password] is right (forgotten Privacy PIN, #42). */
    suspend fun verifyPassword(password: String): AuthResult<String> =
        if (password.isEmpty()) AuthResult.Failure(AuthError.InvalidCredentials) else repository.verifyPassword(password)

    fun signOut() = repository.signOut()

    suspend fun currentRole(): Role? = repository.currentRole()

    companion object {
        const val MIN_PASSWORD_LENGTH = 8
        const val PIN_LENGTH = 6
        const val INVITE_CODE_LENGTH = 20
        private const val MAX_EMAIL_LENGTH = 254
        private const val INVITE_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

        private val EMAIL = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}$")
        private val INVITE_CODE = Regex("^[$INVITE_CODE_ALPHABET]{$INVITE_CODE_LENGTH}$")

        /** Plain email format check; surrounding spaces are ignored. */
        fun isValidEmail(email: String): Boolean {
            val trimmed = email.trim()
            return trimmed.length <= MAX_EMAIL_LENGTH && EMAIL.matches(trimmed)
        }

        fun isValidPassword(password: String): Boolean = password.length >= MIN_PASSWORD_LENGTH

        /** Exactly six ASCII digits (design doc 3.2.3). */
        fun isValidPin(pin: String): Boolean = pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }

        /** Invite codes are entered case-insensitively; surrounding spaces are ignored. */
        fun normalizeInviteCode(code: String): String = code.trim().uppercase().filterNot { it.isWhitespace() || it == '-' }

        /** Twenty characters from the survivor invite alphabet, after [normalizeInviteCode]. */
        fun isValidInviteCode(code: String): Boolean = INVITE_CODE.matches(normalizeInviteCode(code))

        fun isInviteCodeCharacter(character: Char): Boolean = character.uppercaseChar() in INVITE_CODE_ALPHABET
    }
}
