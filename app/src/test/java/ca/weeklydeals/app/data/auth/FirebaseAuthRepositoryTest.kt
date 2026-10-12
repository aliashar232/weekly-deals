package ca.weeklydeals.app.data.auth

import app.cash.turbine.test
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthMultiFactorException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GetTokenResult
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import io.mockk.Called
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.google.firebase.auth.AuthResult as FirebaseAuthResult

class FirebaseAuthRepositoryTest {

    private val auth = mockk<FirebaseAuth>(relaxUnitFun = true)
    private val firestore = mockk<FirebaseFirestore>()
    private val users = mockk<CollectionReference>()
    private val userDocument = mockk<DocumentReference>()
    private val user = mockk<FirebaseUser> { every { uid } returns UID }
    private val logs = mutableListOf<String>()
    private val repository = FirebaseAuthRepository(auth, firestore) { logs += it }

    private fun <T> failed(error: Exception): Task<T> = Tasks.forException(error)

    private fun token(role: String?): Task<GetTokenResult> = Tasks.forResult(
        mockk { every { claims } returns if (role == null) emptyMap() else mapOf("role" to role) },
    )

    private fun signedIn(): Task<FirebaseAuthResult> = Tasks.forResult(mockk { every { user } returns this@FirebaseAuthRepositoryTest.user })

    private fun givenCreateUserSucceeds() {
        every { auth.createUserWithEmailAndPassword(EMAIL, PASSWORD) } returns signedIn()
        every { firestore.collection("users") } returns users
        every { users.document(UID) } returns userDocument
        every { userDocument.set(any()) } returns Tasks.forResult(null)
    }

    private fun givenRoleDocument(role: String?) {
        every { firestore.collection("users") } returns users
        every { users.document(UID) } returns userDocument
        val snapshot = mockk<DocumentSnapshot>()
        every { snapshot.get("role") } returns role
        every { userDocument.get() } returns Tasks.forResult(snapshot)
    }

    // signUp

    @Test
    fun `signUp creates the user, saves the role in Firestore, then refreshes the token`() = runTest {
        givenCreateUserSucceeds()
        every { user.getIdToken(true) } returns token(null)

        val result = repository.signUp(EMAIL, PASSWORD, Role.SURVIVOR)

        assertEquals(AuthResult.Success(Role.SURVIVOR), result)
        verifyOrder {
            auth.createUserWithEmailAndPassword(EMAIL, PASSWORD)
            userDocument.set(match<Map<String, Any>> { it["role"] == "survivor" && it["createdAt"] is FieldValue })
            user.getIdToken(true)
        }
        verify(exactly = 0) { user.delete() }
    }

    @Test
    fun `signUp saves the trusted role value`() = runTest {
        givenCreateUserSucceeds()
        every { user.getIdToken(true) } returns token(null)

        assertEquals(AuthResult.Success(Role.TRUSTED), repository.signUp(EMAIL, PASSWORD, Role.TRUSTED))
        verify { userDocument.set(match<Map<String, Any>> { it["role"] == "trusted" }) }
    }

    @Test
    fun `signUp refuses ADMIN without touching Firebase`() = runTest {
        assertEquals(AuthResult.Failure(AuthError.PermissionDenied), repository.signUp(EMAIL, PASSWORD, Role.ADMIN))

        verify { listOf(auth, firestore) wasNot Called }
    }

    @Test
    fun `signUp deletes the new user when its Firestore role write fails`() = runTest {
        givenCreateUserSucceeds()
        every { userDocument.set(any()) } returns failed(FirebaseNetworkException("offline"))
        every { user.delete() } returns Tasks.forResult(null)

        val result = repository.signUp(EMAIL, PASSWORD, Role.SURVIVOR)

        assertEquals(AuthResult.Failure(AuthError.Network), result)
        verifyOrder {
            user.delete()
            auth.signOut()
        }
        verify(exactly = 0) { user.getIdToken(any()) }
    }

    @Test
    fun `signUp still signs out and returns the original error when cleanup also fails`() = runTest {
        givenCreateUserSucceeds()
        every { userDocument.set(any()) } returns failed(firestoreError(FirebaseFirestoreException.Code.ALREADY_EXISTS))
        every { user.delete() } returns failed(FirebaseNetworkException("offline"))

        val result = repository.signUp(EMAIL, PASSWORD, Role.TRUSTED)

        assertEquals(AuthResult.Failure(AuthError.RoleAlreadySet), result)
        verify { auth.signOut() }
    }

    @Test
    fun `signUp maps a create-user failure and never touches Firestore`() = runTest {
        every { auth.createUserWithEmailAndPassword(EMAIL, PASSWORD) } returns
            failed(FirebaseAuthUserCollisionException("ERROR_EMAIL_ALREADY_IN_USE", "taken"))

        assertEquals(AuthResult.Failure(AuthError.EmailAlreadyInUse), repository.signUp(EMAIL, PASSWORD, Role.SURVIVOR))
        verify { firestore wasNot Called }
    }

    @Test
    fun `signUp succeeds even if the token refresh fails, since the role is already set`() = runTest {
        givenCreateUserSucceeds()
        every { user.getIdToken(true) } returns failed(FirebaseNetworkException("offline"))

        assertEquals(AuthResult.Success(Role.SURVIVOR), repository.signUp(EMAIL, PASSWORD, Role.SURVIVOR))
        verify(exactly = 0) { user.delete() }
    }

    @Test
    fun `logs name only the operation and error type`() = runTest {
        givenCreateUserSucceeds()
        every { userDocument.set(any()) } returns failed(FirebaseNetworkException("offline"))
        every { user.delete() } returns Tasks.forResult(null)

        repository.signUp(EMAIL, PASSWORD, Role.SURVIVOR)

        assertEquals(listOf("signUp failed: Network"), logs)
        assertTrue(logs.none { EMAIL in it || PASSWORD in it })
    }

    // signIn

    @Test
    fun `signIn returns the role from the Firestore user document`() = runTest {
        every { auth.signInWithEmailAndPassword(EMAIL, PASSWORD) } returns signedIn()
        givenRoleDocument("admin")

        assertEquals(AuthResult.Success(Role.ADMIN), repository.signIn(EMAIL, PASSWORD))
    }

    @Test
    fun `signIn signs out an account without a role`() = runTest {
        every { auth.signInWithEmailAndPassword(EMAIL, PASSWORD) } returns signedIn()
        givenRoleDocument(null)
        every { user.getIdToken(false) } returns token(null)

        assertEquals(AuthResult.Failure(AuthError.Unknown), repository.signIn(EMAIL, PASSWORD))
        verify { auth.signOut() }
    }

    @Test
    fun `signIn maps wrong credentials`() = runTest {
        every { auth.signInWithEmailAndPassword(EMAIL, PASSWORD) } returns
            failed(FirebaseAuthInvalidCredentialsException("ERROR_INVALID_CREDENTIAL", "bad"))

        assertEquals(AuthResult.Failure(AuthError.InvalidCredentials), repository.signIn(EMAIL, PASSWORD))
    }

    @Test
    fun `signIn reports a required second factor`() = runTest {
        every { auth.signInWithEmailAndPassword(EMAIL, PASSWORD) } returns
            failed(FirebaseAuthMultiFactorException("ERROR_MULTI_FACTOR_AUTH_REQUIRED", "mfa", mockk(relaxed = true)))

        val result = repository.signIn(EMAIL, PASSWORD)

        assertTrue((result as AuthResult.Failure).error is AuthError.MfaRequired)
        assertEquals(listOf("signIn failed: MfaRequired"), logs)
    }

    // sendPasswordReset

    @Test
    fun `sendPasswordReset succeeds for an existing account`() = runTest {
        every { auth.sendPasswordResetEmail(EMAIL) } returns Tasks.forResult(null)

        assertEquals(AuthResult.Success(Unit), repository.sendPasswordReset(EMAIL))
    }

    @Test
    fun `sendPasswordReset does not reveal that no account exists`() = runTest {
        every { auth.sendPasswordResetEmail(EMAIL) } returns failed(FirebaseAuthInvalidUserException("ERROR_USER_NOT_FOUND", "none"))

        assertEquals(AuthResult.Success(Unit), repository.sendPasswordReset(EMAIL))
    }

    @Test
    fun `sendPasswordReset maps other failures`() = runTest {
        every { auth.sendPasswordResetEmail(EMAIL) } returns failed(FirebaseNetworkException("offline"))

        assertEquals(AuthResult.Failure(AuthError.Network), repository.sendPasswordReset(EMAIL))
    }

    // signOut, currentRole

    @Test
    fun `signOut signs out of Firebase`() {
        repository.signOut()

        verify { auth.signOut() }
    }

    @Test
    fun `currentRole reads the claim, and is null when signed out or unreadable`() = runTest {
        every { auth.currentUser } returns null
        assertEquals(null, repository.currentRole())

        every { auth.currentUser } returns user
        givenRoleDocument(null)
        every { user.getIdToken(false) } returns token("trusted")
        assertEquals(Role.TRUSTED, repository.currentRole())

        every { user.getIdToken(false) } returns token("superuser")
        assertEquals(null, repository.currentRole())

        every { user.getIdToken(false) } returns failed(FirebaseNetworkException("offline"))
        assertEquals(null, repository.currentRole())
    }

    // authState

    @Test
    fun `authState follows ID token changes`() = runTest {
        val listener = slot<FirebaseAuth.IdTokenListener>()
        every { auth.addIdTokenListener(capture(listener)) } just Runs
        fun tokenChanged() = listener.captured.onIdTokenChanged(auth)

        repository.authState.test {
            every { auth.currentUser } returns null
            tokenChanged()
            assertEquals(AuthState.SignedOut, awaitItem())

            every { auth.currentUser } returns user
            givenRoleDocument(null)
            every { user.getIdToken(false) } returns token(null)
            tokenChanged()
            assertEquals(AuthState.MissingRole(UID), awaitItem())

            givenRoleDocument("survivor")
            tokenChanged()
            assertEquals(AuthState.SignedIn(UID, Role.SURVIVOR), awaitItem())

            tokenChanged()
            expectNoEvents()

            every { userDocument.get() } returns failed(FirebaseNetworkException("offline"))
            tokenChanged()
            assertEquals(AuthState.RoleUnavailable(UID), awaitItem())

            cancelAndIgnoreRemainingEvents()
        }
        verify { auth.removeIdTokenListener(listener.captured) }
    }

    private companion object {
        const val UID = "uid-1"
        const val EMAIL = "sam@example.test"
        const val PASSWORD = "fake-password-1"
    }
}
