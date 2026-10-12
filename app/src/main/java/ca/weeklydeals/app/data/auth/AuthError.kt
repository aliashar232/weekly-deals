package ca.weeklydeals.app.data.auth

/** Why an auth operation failed. ViewModels map these to cover-app-safe messages. */
sealed interface AuthError {
    data object InvalidEmail : AuthError
    data object WeakPassword : AuthError
    data object EmailAlreadyInUse : AuthError

    /** Wrong password or no such account; the two are deliberately not told apart. */
    data object InvalidCredentials : AuthError
    data object Network : AuthError
    data object TooManyRequests : AuthError

    /** Sign-in needs a second factor (admin TOTP, design doc 3.2.4); pass the challenge to the MFA step. */
    data class MfaRequired(val challenge: MfaChallenge) : AuthError
    data object RoleAlreadySet : AuthError
    data object PermissionDenied : AuthError

    /** The sign-up invite code is unknown, malformed or already used (#10). */
    data object InvalidInvite : AuthError

    /** The sign-up invite code was real but has expired (#10). */
    data object InviteExpired : AuthError
    data object Unknown : AuthError
}

/** Opaque handle for finishing a multi-factor sign-in. The Firebase implementation keeps its resolver inside. */
interface MfaChallenge {
    /** Second factors the account has enrolled, e.g. "totp". */
    val factorIds: List<String>
}
