package ca.weeklydeals.app.ui.auth

import app.cash.turbine.test
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import ca.weeklydeals.app.data.auth.AuthError
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.auth.FakeAuthRepository
import ca.weeklydeals.app.data.auth.FakeAuthRepository.Call
import ca.weeklydeals.app.data.auth.Role
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val dispatcher: TestDispatcher = StandardTestDispatcher()
    private val repository = FakeAuthRepository()
    private lateinit var viewModel: AuthViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = AuthViewModel(AuthManager(repository))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `createAccount signs up a survivor and reports AccountCreated`() = runTest(dispatcher) {
        viewModel.createAccount("sam@example.test", "password1")
        runCurrent()

        assertEquals(listOf(Call.SignUp("sam@example.test", "password1", Role.SURVIVOR)), repository.calls)
        assertEquals(AuthFormState(completed = AuthCompletion.AccountCreated(Role.SURVIVOR)), viewModel.state.value)
    }

    @Test
    fun `a blank invite code is still a survivor sign-up`() = runTest(dispatcher) {
        viewModel.createAccount("sam@example.test", "password1", "  ")
        runCurrent()

        assertEquals(listOf(Call.SignUp("sam@example.test", "password1", Role.SURVIVOR, null)), repository.calls)
        assertEquals(AuthCompletion.AccountCreated(Role.SURVIVOR), viewModel.state.value.completed)
    }

    @Test
    fun `an invite code signs up a trusted account with the code`() = runTest(dispatcher) {
        viewModel.createAccount("sam@example.test", "password1", "abcdefghjklmnpqrstuv")
        runCurrent()

        assertEquals(listOf(Call.SignUp("sam@example.test", "password1", Role.TRUSTED, "ABCDEFGHJKLMNPQRSTUV")), repository.calls)
        assertEquals(AuthFormState(completed = AuthCompletion.AccountCreated(Role.TRUSTED)), viewModel.state.value)
    }

    @Test
    fun `a rejected invite code shows the cover-safe message`() = runTest(dispatcher) {
        repository.signUpResult = AuthResult.Failure(AuthError.InvalidInvite)

        viewModel.createAccount("sam@example.test", "password1", "ABCDEFGHJKLMNPQRSTUV")
        runCurrent()

        assertEquals(
            AuthFormState(message = FormMessage(UiText.Resource(R.string.auth_invalid_invite))),
            viewModel.state.value,
        )
    }

    @Test
    fun `createAccount shows the error message on failure`() = runTest(dispatcher) {
        repository.signUpResult = AuthResult.Failure(AuthError.EmailAlreadyInUse)

        viewModel.createAccount("sam@example.test", "password1")
        runCurrent()

        assertEquals(
            AuthFormState(message = FormMessage(UiText.Resource(R.string.auth_email_in_use))),
            viewModel.state.value,
        )
    }

    @Test
    fun `invalid input is reported without calling the repository`() = runTest(dispatcher) {
        viewModel.createAccount("not-an-email", "password1")
        runCurrent()

        assertEquals(FormMessage(UiText.Resource(R.string.auth_invalid_email)), viewModel.state.value.message)
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `busy while a request runs, and a second tap is ignored`() = runTest(dispatcher) {
        val pause = CompletableDeferred<Unit>()
        repository.pause = pause

        viewModel.logIn("sam@example.test", "password1")
        runCurrent()
        assertTrue(viewModel.state.value.busy)

        viewModel.logIn("sam@example.test", "password1")
        runCurrent()
        assertEquals(1, repository.calls.size)

        pause.complete(Unit)
        runCurrent()
        assertFalse(viewModel.state.value.busy)
    }

    @Test
    fun `a new attempt clears the previous message`() = runTest(dispatcher) {
        repository.signInResult = AuthResult.Failure(AuthError.InvalidCredentials)
        viewModel.logIn("sam@example.test", "wrong-password")
        runCurrent()
        assertEquals(FormMessage(UiText.Resource(R.string.auth_invalid_credentials)), viewModel.state.value.message)

        repository.pause = CompletableDeferred()
        viewModel.logIn("sam@example.test", "password1")
        runCurrent()

        assertNull(viewModel.state.value.message)
    }

    @Test
    fun `logIn reports the signed-in role`() = runTest(dispatcher) {
        repository.signInResult = AuthResult.Success(Role.TRUSTED)

        viewModel.logIn("sam@example.test", "password1")
        runCurrent()

        assertEquals(AuthCompletion.SignedIn(Role.TRUSTED), viewModel.state.value.completed)
    }

    @Test
    fun `completionHandled and clearMessage reset the one-time state`() = runTest(dispatcher) {
        viewModel.logIn("sam@example.test", "password1")
        runCurrent()
        viewModel.completionHandled()
        assertNull(viewModel.state.value.completed)

        repository.signInResult = AuthResult.Failure(AuthError.Network)
        viewModel.logIn("sam@example.test", "password1")
        runCurrent()
        viewModel.clearMessage()
        assertNull(viewModel.state.value.message)
    }

    @Test
    fun `password reset gives the same answer whether or not the account exists`() = runTest(dispatcher) {
        viewModel.sendPasswordReset("sam@example.test")
        runCurrent()

        assertEquals(FormMessage(AuthMessages.RESET_SENT, isError = false), viewModel.state.value.message)
        assertEquals(listOf(Call.SendPasswordReset("sam@example.test")), repository.calls)
    }

    @Test
    fun `password reset asks for the email first when it is missing`() = runTest(dispatcher) {
        viewModel.sendPasswordReset("")
        runCurrent()

        assertEquals(FormMessage(AuthMessages.RESET_NEEDS_EMAIL), viewModel.state.value.message)
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `password reset shows connection problems`() = runTest(dispatcher) {
        repository.passwordResetResult = AuthResult.Failure(AuthError.Network)

        viewModel.sendPasswordReset("sam@example.test")
        runCurrent()

        assertEquals(FormMessage(AuthMessages.forError(AuthError.Network)), viewModel.state.value.message)
    }

    @Test
    fun `signedIn follows the auth state`() = runTest(dispatcher) {
        viewModel.signedIn.test {
            assertFalse(awaitItem())

            repository.state.value = AuthState.SignedIn("uid", Role.SURVIVOR)
            assertTrue(awaitItem())

            // An incomplete account counts as signed out; an offline one stays signed in.
            repository.state.value = AuthState.MissingRole("uid")
            assertFalse(awaitItem())
            repository.state.value = AuthState.RoleUnavailable("uid")
            assertTrue(awaitItem())

            viewModel.signOut()
            assertFalse(awaitItem())
            assertEquals(Call.SignOut, repository.calls.last())
        }
    }
}
