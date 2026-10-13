package ca.weeklydeals.app.data.auth

import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.MultiFactor
import com.google.firebase.auth.MultiFactorInfo
import com.google.firebase.auth.MultiFactorResolver
import com.google.firebase.auth.MultiFactorSession
import com.google.firebase.auth.TotpMultiFactorAssertion
import com.google.firebase.auth.TotpMultiFactorGenerator
import com.google.firebase.auth.TotpSecret
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.google.firebase.auth.AuthResult as FirebaseAuthResult

class FirebaseAdminMfaRepositoryTest {

    private val auth = mockk<FirebaseAuth>(relaxUnitFun = true)
    private val firestore = mockk<FirebaseFirestore>()
    private val multiFactor = mockk<MultiFactor>()
    private val user = mockk<FirebaseUser> {
        every { multiFactor } returns this@FirebaseAdminMfaRepositoryTest.multiFactor
        every { email } returns "admin@example.test"
    }
    private val logs = mutableListOf<String>()
    private val repository = FirebaseAdminMfaRepository(auth, firestore) { logs += it }
    private val assertion = mockk<TotpMultiFactorAssertion>()

    @Before
    fun setUp() {
        mockkStatic(TotpMultiFactorGenerator::class)
        every { auth.currentUser } returns user
    }

    @After
    fun tearDown() {
        unmockkStatic(TotpMultiFactorGenerator::class)
    }

    private fun resolverWithTotp(): MultiFactorResolver {
        val hint = mockk<MultiFactorInfo> {
            every { factorId } returns TotpMultiFactorGenerator.FACTOR_ID
            every { uid } returns "enrollment-1"
        }
        return mockk { every { hints } returns listOf(hint) }
    }

    @Test
    fun `resolveSignIn uses the totp hint and returns the role`() = runTest {
        val resolver = resolverWithTotp()
        every { TotpMultiFactorGenerator.getAssertionForSignIn("enrollment-1", "123456") } returns assertion
        val signedIn = mockk<FirebaseAuthResult> { every { this@mockk.user } returns this@FirebaseAdminMfaRepositoryTest.user }
        every { resolver.resolveSignIn(assertion) } returns Tasks.forResult(signedIn)
        every { user.getIdToken(false) } returns Tasks.forResult(mockk { every { claims } returns mapOf("role" to "admin") })

        val result = repository.resolveSignIn(FirebaseMfaChallenge(resolver), "123456")

        assertEquals(AuthResult.Success(Role.ADMIN), result)
    }

    @Test
    fun `resolveSignIn maps a wrong code without logging it`() = runTest {
        val resolver = resolverWithTotp()
        every { TotpMultiFactorGenerator.getAssertionForSignIn(any(), any()) } returns assertion
        every { resolver.resolveSignIn(assertion) } returns
            Tasks.forException(FirebaseAuthInvalidCredentialsException("ERROR_INVALID_VERIFICATION_CODE", "bad"))

        val result = repository.resolveSignIn(FirebaseMfaChallenge(resolver), "654321")

        assertEquals(AuthResult.Failure(AuthError.InvalidCredentials), result)
        assertTrue(logs.none { "654321" in it })
    }

    @Test
    fun `resolveSignIn fails for a challenge from elsewhere`() = runTest {
        val foreign = object : MfaChallenge { override val factorIds = listOf("totp") }

        assertEquals(AuthResult.Failure(AuthError.Unknown), repository.resolveSignIn(foreign, "123456"))
    }

    @Test
    fun `hasSecondFactor reads the enrolled factors`() = runTest {
        every { multiFactor.enrolledFactors } returns emptyList()
        assertFalse(repository.hasSecondFactor())

        every { multiFactor.enrolledFactors } returns listOf(mockk())
        assertTrue(repository.hasSecondFactor())
    }

    @Test
    fun `isSecondFactorRequired defaults to true and fails closed`() = runTest {
        val doc = mockk<DocumentReference>()
        every { firestore.document("config/adminSecurity") } returns doc
        val snapshot = mockk<DocumentSnapshot>()
        every { doc.get() } returns Tasks.forResult(snapshot)

        every { snapshot.getBoolean("mfaRequired") } returns null
        assertTrue(repository.isSecondFactorRequired())

        every { snapshot.getBoolean("mfaRequired") } returns false
        assertFalse(repository.isSecondFactorRequired())

        every { doc.get() } returns Tasks.forException(IllegalStateException("denied"))
        assertTrue(repository.isSecondFactorRequired())
    }

    @Test
    fun `enrollment generates a secret, then enrolls and refreshes the token`() = runTest {
        val session = mockk<MultiFactorSession>()
        val secret = mockk<TotpSecret> {
            every { sharedSecretKey } returns "KEY"
            every { generateQrCodeUrl("admin@example.test", "Weekly Deals") } returns "otpauth://totp/x"
        }
        every { multiFactor.session } returns Tasks.forResult(session)
        every { TotpMultiFactorGenerator.generateSecret(session) } returns Tasks.forResult(secret)

        val started = repository.startTotpEnrollment()
        val enrollment = (started as AuthResult.Success).value
        assertEquals("KEY", enrollment.sharedSecretKey)
        assertEquals("otpauth://totp/x", enrollment.qrCodeUri)

        every { TotpMultiFactorGenerator.getAssertionForEnrollment(secret, "123456") } returns assertion
        every { multiFactor.enroll(assertion, "Authenticator") } returns Tasks.forResult(null)
        every { user.getIdToken(true) } returns Tasks.forResult(mockk())

        assertEquals(AuthResult.Success(Unit), repository.finishTotpEnrollment(enrollment, "123456"))
        verify { user.getIdToken(true) }
        assertTrue(logs.none { "KEY" in it || "admin@example.test" in it })
    }
}
