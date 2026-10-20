package ca.weeklydeals.app.ui.settings

import ca.weeklydeals.app.data.auth.AuthError
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.data.auth.FakeAuthRepository
import ca.weeklydeals.app.data.auth.FakeAuthRepository.Call
import ca.weeklydeals.app.ui.auth.AuthMessages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ResetPinViewModelTest {

    private val auth = FakeAuthRepository()
    private val resets = mutableListOf<Pair<String, String>>()
    private var resetResult = true
    private val viewModel = ResetPinViewModel(
        verifyPassword = AuthManager(auth)::verifyPassword,
        resetPin = { uid, pin ->
            resets += uid to pin
            resetResult
        },
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a verified account resets the pin`() = runTest {
        viewModel.submit(PASSWORD, NEW, NEW)

        assertEquals(PinFormState(done = true), viewModel.state.value)
        assertEquals(listOf<Call>(Call.VerifyPassword(PASSWORD)), auth.calls)
        assertEquals(listOf(FakeAuthRepository.FAKE_UID to NEW), resets)
    }

    @Test
    fun `a wrong password resets nothing`() = runTest {
        auth.verifyPasswordResult = AuthResult.Failure(AuthError.InvalidCredentials)

        viewModel.submit(PASSWORD, NEW, NEW)

        assertEquals(PinFormState(error = PinMessages.WRONG_PASSWORD), viewModel.state.value)
        assertEquals(emptyList<Pair<String, String>>(), resets)
    }

    @Test
    fun `an outage shows the ordinary connection message`() = runTest {
        auth.verifyPasswordResult = AuthResult.Failure(AuthError.Network)

        viewModel.submit(PASSWORD, NEW, NEW)

        assertEquals(AuthMessages.forError(AuthError.Network), viewModel.state.value.error)
        assertEquals(emptyList<Pair<String, String>>(), resets)
    }

    @Test
    fun `another account cannot reset and is told only that it failed`() = runTest {
        resetResult = false

        viewModel.submit(PASSWORD, NEW, NEW)

        assertEquals(PinFormState(error = PinMessages.RESET_FAILED), viewModel.state.value)
    }

    @Test
    fun `a new PIN equal to the emergency alert code is refused before the account is checked`() = runTest {
        val guarded = ResetPinViewModel(AuthManager(auth)::verifyPassword, { _, _ -> true }, isAlertCode = { it == NEW })

        guarded.submit(PASSWORD, NEW, NEW)

        assertEquals(PinFormState(error = AlertCodeMessages.PIN_IS_ALERT_CODE), guarded.state.value)
        assertEquals(emptyList<Call>(), auth.calls)
    }

    @Test
    fun `input is checked before the account`() = runTest {
        viewModel.submit("", NEW, NEW)
        assertEquals(PinMessages.PASSWORD_NEEDED, viewModel.state.value.error)
        viewModel.submit(PASSWORD, "1234", "1234")
        assertEquals(PinMessages.NEW_FORMAT, viewModel.state.value.error)
        viewModel.submit(PASSWORD, NEW, "715265")
        assertEquals(PinMessages.MISMATCH, viewModel.state.value.error)

        assertEquals(emptyList<Call>(), auth.calls)
    }

    private companion object {
        const val PASSWORD = "fake-password-1"
        const val NEW = "715264"
    }
}
