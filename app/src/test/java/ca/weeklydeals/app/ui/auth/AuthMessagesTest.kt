package ca.weeklydeals.app.ui.auth

import ca.weeklydeals.app.data.auth.AuthError
import ca.weeklydeals.app.data.auth.MfaChallenge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AuthMessagesTest {

    private val allErrors = listOf(
        AuthError.InvalidEmail,
        AuthError.WeakPassword,
        AuthError.EmailAlreadyInUse,
        AuthError.InvalidCredentials,
        AuthError.Network,
        AuthError.TooManyRequests,
        AuthError.MfaRequired(object : MfaChallenge { override val factorIds = listOf("totp") }),
        AuthError.RoleAlreadySet,
        AuthError.PermissionDenied,
        AuthError.InvalidInvite,
        AuthError.InviteExpired,
        AuthError.Unknown,
    )

    @Test
    fun `wrong password and unknown account read the same`() {
        assertEquals("Email or password is incorrect.", AuthMessages.forError(AuthError.InvalidCredentials))
    }

    @Test
    fun `internal role errors fall back to a generic message`() {
        val generic = "Something went wrong. Please try again."
        assertEquals(generic, AuthMessages.forError(AuthError.RoleAlreadySet))
        assertEquals(generic, AuthMessages.forError(AuthError.PermissionDenied))
        assertEquals(generic, AuthMessages.forError(AuthError.Unknown))
    }

    @Test
    fun `invite code errors read like an ordinary code`() {
        assertEquals("That code isn't valid. Check it and try again.", AuthMessages.forError(AuthError.InvalidInvite))
        assertEquals("That code has expired. Ask for a new one.", AuthMessages.forError(AuthError.InviteExpired))
    }

    @Test
    fun `no message hints at the hidden app`() {
        val giveaways = listOf(
            "safety", "safe", "survivor", "trusted", "trust", "support", "pairing", "admin", "pin", "role", "abuse", "hidden",
            "private space",
        )
        val messages = allErrors.map(AuthMessages::forError) + allErrors.map(AuthMessages::forMfaError) +
            AuthMessages.RESET_SENT + AuthMessages.RESET_NEEDS_EMAIL + AuthMessages.MFA_PROMPT +
            AuthMessages.MFA_CODE_FORMAT + AuthMessages.MFA_CODE_REJECTED
        for (message in messages) {
            for (word in giveaways) {
                assertFalse("\"$message\" mentions \"$word\"", Regex("\\b$word\\b", RegexOption.IGNORE_CASE).containsMatchIn(message))
            }
        }
    }

    @Test
    fun `mfa challenge asks for the authenticator code`() {
        val challenge = object : MfaChallenge { override val factorIds = listOf("totp") }
        assertEquals(AuthMessages.MFA_PROMPT, AuthMessages.forError(AuthError.MfaRequired(challenge)))
        assertEquals(AuthMessages.MFA_CODE_REJECTED, AuthMessages.forMfaError(AuthError.InvalidCredentials))
        assertEquals(AuthMessages.forError(AuthError.Network), AuthMessages.forMfaError(AuthError.Network))
    }
}
