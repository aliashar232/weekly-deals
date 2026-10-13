package ca.weeklydeals.app.data.auth

import ca.weeklydeals.app.data.auth.AuthManager.Companion.isValidEmail
import ca.weeklydeals.app.data.auth.AuthManager.Companion.isValidPassword
import ca.weeklydeals.app.data.auth.AuthManager.Companion.isValidPin
import ca.weeklydeals.app.data.auth.FakeAuthRepository.Call
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthManagerTest {

    private val invite = "ABCDEFGHJKLMNPQRSTUV"

    private val repository = FakeAuthRepository()
    private val manager = AuthManager(repository)

    @Test
    fun `accepts ordinary email addresses`() {
        listOf("sam@example.test", "first.last+deals@mail.example.ca", "  padded@example.test  ", "a_b-c@sub-domain.example.org")
            .forEach { assertTrue(it, isValidEmail(it)) }
    }

    @Test
    fun `rejects malformed email addresses`() {
        listOf("", "   ", "sam", "sam@", "@example.test", "sam@example", "sam@example.", "sam @example.test", "sam@exa mple.test", "sam@@example.test", "sam@example.t")
            .forEach { assertFalse(it, isValidEmail(it)) }
    }

    @Test
    fun `rejects an email longer than 254 characters`() {
        val local = "a".repeat(64)
        val domain = "b".repeat(63) + "." + "c".repeat(63) + "." + "d".repeat(57) + ".test"
        assertFalse(isValidEmail("$local@$domain"))
    }

    @Test
    fun `password needs at least 8 characters`() {
        assertFalse(isValidPassword(""))
        assertFalse(isValidPassword("1234567"))
        assertTrue(isValidPassword("12345678"))
        assertTrue(isValidPassword("a much longer passphrase"))
    }

    @Test
    fun `PIN must be exactly six ASCII digits`() {
        assertTrue(isValidPin("482913"))
        assertTrue(isValidPin("000000"))
        listOf("", "48291", "4829130", "48291a", "#48291", "482 13", " 48291", "４８２９１３", "٤٨٢٩١٣")
            .forEach { assertFalse(it, isValidPin(it)) }
    }

    @Test
    fun `signUp trims the email and delegates valid input`() = runTest {
        val result = manager.signUp("  sam@example.test ", "password1", Role.SURVIVOR)

        assertEquals(AuthResult.Success(Role.SURVIVOR), result)
        assertEquals(listOf(Call.SignUp("sam@example.test", "password1", Role.SURVIVOR)), repository.calls)
    }

    @Test
    fun `signUp rejects an invalid email without calling the repository`() = runTest {
        assertEquals(AuthResult.Failure(AuthError.InvalidEmail), manager.signUp("sam", "password1", Role.TRUSTED))
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `signUp rejects a short password without calling the repository`() = runTest {
        assertEquals(AuthResult.Failure(AuthError.WeakPassword), manager.signUp("sam@example.test", "short", Role.TRUSTED))
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `signUp passes repository failures through`() = runTest {
        repository.signUpResult = AuthResult.Failure(AuthError.EmailAlreadyInUse)

        assertEquals(AuthResult.Failure(AuthError.EmailAlreadyInUse), manager.signUp("sam@example.test", "password1", Role.SURVIVOR))
    }

    @Test
    fun `signUp normalises an invite code and passes it with the trusted role`() = runTest {
        assertEquals(AuthResult.Success(Role.TRUSTED), manager.signUp("sam@example.test", "password1", Role.TRUSTED, " abcdefgh-jklmnpqrstuv "))

        assertEquals(listOf(Call.SignUp("sam@example.test", "password1", Role.TRUSTED, invite)), repository.calls)
    }

    @Test
    fun `signUp treats a blank invite code as no code`() = runTest {
        manager.signUp("sam@example.test", "password1", Role.SURVIVOR, "   ")

        assertEquals(listOf(Call.SignUp("sam@example.test", "password1", Role.SURVIVOR, null)), repository.calls)
    }

    @Test
    fun `trusted sign-up requires the survivor invite`() = runTest {
        assertEquals(
            AuthResult.Failure(AuthError.InviteRequired),
            manager.signUp("sam@example.test", "password1", Role.TRUSTED),
        )
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `signUp rejects an invite code for a non-trusted role or in the wrong format without calling the repository`() = runTest {
        assertEquals(AuthResult.Failure(AuthError.PermissionDenied), manager.signUp("sam@example.test", "password1", Role.SURVIVOR, invite))
        assertEquals(AuthResult.Failure(AuthError.InvalidInvite), manager.signUp("sam@example.test", "password1", Role.TRUSTED, "ABC"))
        assertEquals(AuthResult.Failure(AuthError.InvalidInvite), manager.signUp("sam@example.test", "password1", Role.TRUSTED, "ABCD234!"))
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `invite code is twenty characters from the survivor code alphabet`() {
        listOf(invite, invite.lowercase(), " abcdefgh-jklmnpqrstuv ").forEach { assertTrue(it, AuthManager.isValidInviteCode(it)) }
        listOf("", "ABCDEFGHJKLMNPQRSTU", "ABCDEFGHJKLMNPQRSTUVX", "ABCDEFGHJKLMNPQRSTU0", "ABCDEFGHJKLMNPQRSTUI")
            .forEach { assertFalse(it, AuthManager.isValidInviteCode(it)) }
    }

    @Test
    fun `signIn does not apply the sign-up password length rule`() = runTest {
        repository.signInResult = AuthResult.Success(Role.TRUSTED)

        assertEquals(AuthResult.Success(Role.TRUSTED), manager.signIn("sam@example.test", "short"))
        assertEquals(listOf(Call.SignIn("sam@example.test", "short")), repository.calls)
    }

    @Test
    fun `signIn rejects an invalid email or empty password without calling the repository`() = runTest {
        assertEquals(AuthResult.Failure(AuthError.InvalidEmail), manager.signIn("not-an-email", "password1"))
        assertEquals(AuthResult.Failure(AuthError.InvalidCredentials), manager.signIn("sam@example.test", ""))
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `sendPasswordReset validates the email first`() = runTest {
        assertEquals(AuthResult.Failure(AuthError.InvalidEmail), manager.sendPasswordReset("sam@"))
        assertTrue(repository.calls.isEmpty())

        assertEquals(AuthResult.Success(Unit), manager.sendPasswordReset(" sam@example.test"))
        assertEquals(listOf(Call.SendPasswordReset("sam@example.test")), repository.calls)
    }

    @Test
    fun `signOut and currentRole delegate to the repository`() = runTest {
        manager.signIn("sam@example.test", "password1")
        assertEquals(Role.SURVIVOR, manager.currentRole())

        manager.signOut()

        assertEquals(null, manager.currentRole())
        assertEquals(Call.SignOut, repository.calls.last())
    }
}
