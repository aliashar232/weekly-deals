package ca.weeklydeals.app.ui.auth

import ca.weeklydeals.app.data.auth.AuthError
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText

/** A message shown under the account form. */
data class FormMessage(val text: UiText, val isError: Boolean = true)

internal object AuthMessages {
    val RESET_SENT = UiText.Resource(R.string.auth_reset_sent)
    val RESET_NEEDS_EMAIL = UiText.Resource(R.string.auth_reset_needs_email)
    val MFA_PROMPT = UiText.Resource(R.string.auth_mfa_prompt)
    val MFA_CODE_FORMAT = UiText.Resource(R.string.auth_mfa_format)
    val MFA_CODE_REJECTED = UiText.Resource(R.string.auth_mfa_rejected)

    /** Ordinary shopping-app wording: nothing hints at the hidden app. */
    fun forError(error: AuthError): UiText.Resource = when (error) {
        AuthError.InvalidEmail -> UiText.Resource(R.string.auth_invalid_email)
        AuthError.WeakPassword -> UiText.Resource(R.string.auth_weak_password)
        AuthError.EmailAlreadyInUse -> UiText.Resource(R.string.auth_email_in_use)
        AuthError.InvalidCredentials -> UiText.Resource(R.string.auth_invalid_credentials)
        AuthError.Network -> UiText.Resource(R.string.auth_network)
        AuthError.TooManyRequests -> UiText.Resource(R.string.auth_too_many_requests)
        is AuthError.MfaRequired -> MFA_PROMPT
        AuthError.InviteRequired -> UiText.Resource(R.string.auth_invite_required)
        AuthError.InvalidInvite -> UiText.Resource(R.string.auth_invalid_invite)
        AuthError.InviteExpired -> UiText.Resource(R.string.auth_expired_invite)
        AuthError.RoleAlreadySet,
        AuthError.PermissionDenied,
        AuthError.Unknown,
        -> UiText.Resource(R.string.auth_unknown_error)
    }

    /** Errors from the code step: a wrong or expired code reads as such, not as a bad password. */
    fun forMfaError(error: AuthError): UiText.Resource = when (error) {
        AuthError.InvalidCredentials, AuthError.InvalidEmail -> MFA_CODE_REJECTED
        else -> forError(error)
    }
}
