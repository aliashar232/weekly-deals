package ca.weeklydeals.app.data.auth

import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthMultiFactorException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.MultiFactorInfo
import com.google.firebase.auth.MultiFactorResolver
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.FirebaseFunctionsException.Code
import com.google.firebase.firestore.FirebaseFirestoreException.Code as FirestoreCode
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthErrorMapperTest {

    private fun map(error: Throwable) = AuthErrorMapper.map(error)

    @Test
    fun `weak password wins over its invalid-credentials parent`() {
        assertEquals(AuthError.WeakPassword, map(FirebaseAuthWeakPasswordException("ERROR_WEAK_PASSWORD", "weak", "too short")))
    }

    @Test
    fun `invalid credentials are split by error code`() {
        assertEquals(AuthError.InvalidEmail, map(FirebaseAuthInvalidCredentialsException("ERROR_INVALID_EMAIL", "bad")))
        assertEquals(AuthError.InvalidCredentials, map(FirebaseAuthInvalidCredentialsException("ERROR_WRONG_PASSWORD", "bad")))
        assertEquals(AuthError.InvalidCredentials, map(FirebaseAuthInvalidCredentialsException("ERROR_INVALID_CREDENTIAL", "bad")))
    }

    @Test
    fun `a missing or disabled account looks like wrong credentials`() {
        assertEquals(AuthError.InvalidCredentials, map(FirebaseAuthInvalidUserException("ERROR_USER_NOT_FOUND", "none")))
        assertEquals(AuthError.InvalidCredentials, map(FirebaseAuthInvalidUserException("ERROR_USER_DISABLED", "off")))
    }

    @Test
    fun `email collision maps to EmailAlreadyInUse`() {
        assertEquals(AuthError.EmailAlreadyInUse, map(FirebaseAuthUserCollisionException("ERROR_EMAIL_ALREADY_IN_USE", "taken")))
    }

    @Test
    fun `multi-factor sign-in carries the resolver in the challenge`() {
        val totp = mockk<MultiFactorInfo> { every { factorId } returns "totp" }
        val resolver = mockk<MultiFactorResolver> { every { hints } returns listOf(totp) }

        val error = map(FirebaseAuthMultiFactorException("ERROR_MULTI_FACTOR_AUTH_REQUIRED", "mfa", resolver))

        assertTrue(error is AuthError.MfaRequired)
        val challenge = (error as AuthError.MfaRequired).challenge
        assertEquals(listOf("totp"), challenge.factorIds)
        assertSame(resolver, (challenge as FirebaseMfaChallenge).resolver)
    }

    @Test
    fun `rate limiting and network failures`() {
        assertEquals(AuthError.TooManyRequests, map(FirebaseTooManyRequestsException("slow down")))
        assertEquals(AuthError.Network, map(FirebaseNetworkException("offline")))
    }

    @Test
    fun `a refused connection reported as an internal error is a network failure`() {
        listOf(
            "Failed to connect to /127.0.0.1:9099",
            "unexpected end of stream on com.android.okhttp.Address@93aa0014",
            "Unable to resolve host \"identitytoolkit.googleapis.com\"",
            "Connection reset",
            "timeout",
        ).forEach {
            assertEquals(it, AuthError.Network, map(FirebaseException("An internal error has occurred. [ $it ]")))
        }
        assertEquals(AuthError.Network, map(FirebaseException("An internal error has occurred.", IOException("reset"))))
        assertEquals(AuthError.Unknown, map(FirebaseException("An internal error has occurred. [ CONFIGURATION_NOT_FOUND ]")))
    }

    @Test
    fun `functions error codes`() {
        assertEquals(AuthError.RoleAlreadySet, map(functionsError(Code.ALREADY_EXISTS)))
        assertEquals(AuthError.PermissionDenied, map(functionsError(Code.PERMISSION_DENIED)))
        assertEquals(AuthError.Network, map(functionsError(Code.UNAVAILABLE)))
        assertEquals(AuthError.Network, map(functionsError(Code.DEADLINE_EXCEEDED)))
        assertEquals(AuthError.TooManyRequests, map(functionsError(Code.RESOURCE_EXHAUSTED)))
    }

    @Test
    fun `functions INTERNAL is a network failure only when caused by IO`() {
        assertEquals(AuthError.Network, map(functionsError(Code.INTERNAL, IOException("reset"))))
        assertEquals(AuthError.Unknown, map(functionsError(Code.INTERNAL)))
    }

    @Test
    fun `other functions codes are Unknown`() {
        listOf(Code.INVALID_ARGUMENT, Code.UNAUTHENTICATED, Code.NOT_FOUND, Code.FAILED_PRECONDITION, Code.UNKNOWN)
            .forEach { assertEquals(it.name, AuthError.Unknown, map(functionsError(it))) }
    }

    @Test
    fun `Firestore error codes`() {
        assertEquals(AuthError.RoleAlreadySet, map(firestoreError(FirestoreCode.ALREADY_EXISTS)))
        assertEquals(AuthError.PermissionDenied, map(firestoreError(FirestoreCode.PERMISSION_DENIED)))
        assertEquals(AuthError.Network, map(firestoreError(FirestoreCode.UNAVAILABLE)))
        assertEquals(AuthError.Network, map(firestoreError(FirestoreCode.DEADLINE_EXCEEDED)))
        assertEquals(AuthError.TooManyRequests, map(firestoreError(FirestoreCode.RESOURCE_EXHAUSTED)))
    }

    @Test
    fun `Firestore INTERNAL is a network failure only when caused by IO`() {
        assertEquals(AuthError.Network, map(firestoreError(FirestoreCode.INTERNAL, IOException("reset"))))
        assertEquals(AuthError.Unknown, map(firestoreError(FirestoreCode.INTERNAL)))
    }

    @Test
    fun `other Firestore codes are Unknown`() {
        listOf(FirestoreCode.INVALID_ARGUMENT, FirestoreCode.UNAUTHENTICATED, FirestoreCode.NOT_FOUND, FirestoreCode.UNKNOWN)
            .forEach { assertEquals(it.name, AuthError.Unknown, map(firestoreError(it))) }
    }

    // Trusted sign-up with an invite code (#10)

    private fun mapInvite(error: Throwable) = AuthErrorMapper.map(error, inviteSignUp = true)

    private fun functionsErrorSaying(errorCode: Code, errorMessage: String): FirebaseFunctionsException =
        mockk(relaxed = true) {
            every { code } returns errorCode
            every { message } returns errorMessage
        }

    @Test
    fun `a rejected invite code maps to InvalidInvite`() {
        listOf(Code.NOT_FOUND, Code.INVALID_ARGUMENT, Code.FAILED_PRECONDITION)
            .forEach { assertEquals(it.name, AuthError.InvalidInvite, mapInvite(functionsError(it))) }
    }

    @Test
    fun `only the server expired message maps to InviteExpired, other deadlines stay Network`() {
        assertEquals(AuthError.InviteExpired, mapInvite(functionsErrorSaying(Code.DEADLINE_EXCEEDED, "That invite code has expired.")))
        assertEquals(AuthError.Network, mapInvite(functionsErrorSaying(Code.DEADLINE_EXCEEDED, "DEADLINE_EXCEEDED")))
        assertEquals(AuthError.Network, map(functionsErrorSaying(Code.DEADLINE_EXCEEDED, "That invite code has expired.")))
    }

    @Test
    fun `other errors map the same during an invite sign-up`() {
        assertEquals(AuthError.RoleAlreadySet, mapInvite(functionsError(Code.ALREADY_EXISTS)))
        assertEquals(AuthError.TooManyRequests, mapInvite(functionsError(Code.RESOURCE_EXHAUSTED)))
        assertEquals(AuthError.Network, mapInvite(functionsError(Code.UNAVAILABLE)))
        assertEquals(AuthError.Unknown, mapInvite(functionsError(Code.UNAUTHENTICATED)))
    }

    @Test
    fun `anything else is Unknown`() {
        assertEquals(AuthError.Unknown, map(IllegalStateException("boom")))
        assertEquals(AuthError.Unknown, map(IOException("plain IO outside Firebase")))
    }
}
