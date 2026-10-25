package ca.weeklydeals.app.ui.auth

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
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
        assertEquals(UiText.Resource(R.string.auth_invalid_credentials), AuthMessages.forError(AuthError.InvalidCredentials))
    }

    @Test
    fun `internal role errors fall back to a generic message`() {
        val generic = UiText.Resource(R.string.auth_unknown_error)
        assertEquals(generic, AuthMessages.forError(AuthError.RoleAlreadySet))
        assertEquals(generic, AuthMessages.forError(AuthError.PermissionDenied))
        assertEquals(generic, AuthMessages.forError(AuthError.Unknown))
    }

    @Test
    fun `invite code errors read like an ordinary code`() {
        assertEquals(UiText.Resource(R.string.auth_invalid_invite), AuthMessages.forError(AuthError.InvalidInvite))
        assertEquals(UiText.Resource(R.string.auth_expired_invite), AuthMessages.forError(AuthError.InviteExpired))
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
        for (resource in messages) {
            val message = resourceText(resource)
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

    // Keep the cover privacy wording check in a plain JVM test while messages now carry IDs.
    private fun resourceText(message: UiText.Resource): String {
        val name = R.string::class.java.fields.first { it.getInt(null) == message.id }.name
        val source = listOf(
            File("src/main/res/values/strings_auth_localized.xml"),
            File("app/src/main/res/values/strings_auth_localized.xml"),
        ).first { it.isFile }
        val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(source).getElementsByTagName("string")
        for (index in 0 until strings.length) {
            val node = strings.item(index)
            if (node.attributes.getNamedItem("name").nodeValue == name) return node.textContent
        }
        error("Missing string resource: $name")
    }

}
