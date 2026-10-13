package ca.weeklydeals.app.ui.auth

import ca.weeklydeals.app.data.admin.FakeAdminMfaRepository
import ca.weeklydeals.app.data.auth.AuthError
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.data.auth.FakeAuthRepository
import ca.weeklydeals.app.data.auth.MfaChallenge
import ca.weeklydeals.app.data.auth.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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
class AuthViewModelMfaTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeAuthRepository()
    private val mfa = FakeAdminMfaRepository()
    private lateinit var viewModel: AuthViewModel

    private val challenge = object : MfaChallenge { override val factorIds = listOf("totp") }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = AuthViewModel(AuthManager(repository), mfa)
        repository.signInResult = AuthResult.Failure(AuthError.MfaRequired(challenge))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `an mfa challenge opens the code step instead of an error`() = runTest(dispatcher) {
        viewModel.logIn("lee@example.test", "password1")
        runCurrent()

        assertEquals(AuthFormState(mfaPending = true), viewModel.state.value)
    }

    @Test
    fun `a correct code finishes sign-in with the role`() = runTest(dispatcher) {
        viewModel.logIn("lee@example.test", "password1")
        runCurrent()

        viewModel.submitMfaCode(" 123456 ")
        runCurrent()

        assertEquals(listOf("resolveSignIn:123456"), mfa.calls)
        assertEquals(AuthFormState(completed = AuthCompletion.SignedIn(Role.ADMIN)), viewModel.state.value)
    }

    @Test
    fun `a wrong code keeps the step open with a code message`() = runTest(dispatcher) {
        mfa.resolveResult = AuthResult.Failure(AuthError.InvalidCredentials)
        viewModel.logIn("lee@example.test", "password1")
        runCurrent()

        viewModel.submitMfaCode("000000")
        runCurrent()

        assertTrue(viewModel.state.value.mfaPending)
        assertEquals(FormMessage(AuthMessages.MFA_CODE_REJECTED), viewModel.state.value.message)
        assertFalse(viewModel.state.value.busy)
    }

    @Test
    fun `a malformed code is not sent`() = runTest(dispatcher) {
        viewModel.logIn("lee@example.test", "password1")
        runCurrent()

        viewModel.submitMfaCode("12a")
        runCurrent()

        assertTrue(mfa.calls.isEmpty())
        assertEquals(FormMessage(AuthMessages.MFA_CODE_FORMAT), viewModel.state.value.message)
    }

    @Test
    fun `cancel and leaving the form drop the challenge`() = runTest(dispatcher) {
        viewModel.logIn("lee@example.test", "password1")
        runCurrent()
        viewModel.cancelMfa()
        assertFalse(viewModel.state.value.mfaPending)
        viewModel.submitMfaCode("123456")
        runCurrent()
        assertTrue(mfa.calls.isEmpty())

        viewModel.logIn("lee@example.test", "password1")
        runCurrent()
        viewModel.clearMessage()
        assertFalse(viewModel.state.value.mfaPending)
        assertNull(viewModel.state.value.message)
    }

    @Test
    fun `code without a pending challenge does nothing`() = runTest(dispatcher) {
        viewModel.submitMfaCode("123456")
        runCurrent()

        assertTrue(mfa.calls.isEmpty())
        assertEquals(AuthFormState(), viewModel.state.value)
    }
}
