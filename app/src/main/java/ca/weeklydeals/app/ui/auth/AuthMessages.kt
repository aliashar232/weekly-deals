package ca.weeklydeals.app.ui.auth

import ca.weeklydeals.app.data.auth.AuthError

/** A message shown under the account form. */
data class FormMessage(val text: String, val isError: Boolean = true)

internal object AuthMessages {
    const val RESET_SENT = "If an account exists for this email, we've sent a link to reset your password."
    const val RESET_NEEDS_EMAIL = "Enter your email address above, then tap \"Forgot password?\" again."
    const val MFA_PROMPT = "Enter the 6-digit code from your authenticator app."
    const val MFA_CODE_FORMAT = "Enter the 6-digit code."
    const val MFA_CODE_REJECTED = "That code didn't work. Check your authenticator app and try again."

    /** Ordinary shopping-app wording: nothing hints at the hidden app. */
    fun forError(error: AuthError): String = when (error) {
        AuthError.InvalidEmail -> "Enter a valid email address."
        AuthError.WeakPassword -> "Choose a stronger password with at least 8 characters."
        AuthError.EmailAlreadyInUse -> "An account with this email already exists."
        AuthError.InvalidCredentials -> "Email or password is incorrect."
        AuthError.Network -> "Can't connect right now. Check your connection and try again."
        AuthError.TooManyRequests -> "Too many attempts. Try again later."
        is AuthError.MfaRequired -> MFA_PROMPT
        AuthError.InviteRequired -> "Enter the invite code shared by the survivor."
        AuthError.InvalidInvite -> "That code isn't valid. Check it and try again."
        AuthError.InviteExpired -> "That code has expired. Ask for a new one."
        AuthError.RoleAlreadySet,
        AuthError.PermissionDenied,
        AuthError.Unknown,
        -> "Something went wrong. Please try again."
    }

    /** Errors from the code step: a wrong or expired code reads as such, not as a bad password. */
    fun forMfaError(error: AuthError): String = when (error) {
        AuthError.InvalidCredentials, AuthError.InvalidEmail -> MFA_CODE_REJECTED
        else -> forError(error)
    }
}
