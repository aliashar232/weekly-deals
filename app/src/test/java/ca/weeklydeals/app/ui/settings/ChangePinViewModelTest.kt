package ca.weeklydeals.app.ui.settings

import app.cash.turbine.test
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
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
class ChangePinViewModelTest {

    private val calls = mutableListOf<Pair<String, String>>()
    private var result: suspend () -> Boolean = { true }
    private val viewModel = ChangePinViewModel(
        changePin = { current, new ->
            calls += current to new
            result()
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
    fun `a valid change goes busy then done`() = runTest {
        val release = CompletableDeferred<Boolean>()
        result = { release.await() }

        viewModel.state.test {
            assertEquals(PinFormState(), awaitItem())
            viewModel.submit(CURRENT, NEW, NEW)
            assertEquals(PinFormState(busy = true), awaitItem())
            release.complete(true)
            assertEquals(PinFormState(done = true), awaitItem())
        }
        assertEquals(listOf(CURRENT to NEW), calls)
    }

    @Test
    fun `a wrong current pin shows an error`() = runTest {
        result = { false }

        viewModel.submit(CURRENT, NEW, NEW)

        assertEquals(PinFormState(error = PinMessages.WRONG_CURRENT), viewModel.state.value)
    }

    @Test
    fun `a storage failure shows an error instead of crashing`() = runTest {
        result = { throw IOException("disk full") }

        viewModel.submit(CURRENT, NEW, NEW)

        assertEquals(PinFormState(error = PinMessages.CHANGE_FAILED), viewModel.state.value)
    }

    @Test
    fun `input is checked on the device before the pin is tried`() = runTest {
        val cases = listOf(
            Triple("12345", NEW, NEW) to PinMessages.CURRENT_FORMAT,
            Triple(CURRENT, "12a456", "12a456") to PinMessages.NEW_FORMAT,
            Triple(CURRENT, NEW, "715265") to PinMessages.MISMATCH,
            Triple(CURRENT, CURRENT, CURRENT) to PinMessages.SAME_AS_CURRENT,
        )
        cases.forEach { (input, message) ->
            viewModel.submit(input.first, input.second, input.third)
            assertEquals(message, viewModel.state.value.error)
        }
        assertEquals(emptyList<Pair<String, String>>(), calls)
    }

    @Test
    fun `a new PIN equal to the emergency alert code is refused`() = runTest {
        val guarded = ChangePinViewModel(changePin = { current, new -> calls += current to new; true }, isAlertCode = { it == NEW })

        guarded.submit(CURRENT, NEW, NEW)

        assertEquals(PinFormState(error = AlertCodeMessages.PIN_IS_ALERT_CODE), guarded.state.value)
        assertEquals(emptyList<Pair<String, String>>(), calls)
    }

    @Test
    fun `restart clears a finished form`() = runTest {
        viewModel.submit(CURRENT, NEW, NEW)
        assertEquals(PinFormState(done = true), viewModel.state.value)

        viewModel.restart()

        assertEquals(PinFormState(), viewModel.state.value)
    }

    private companion object {
        const val CURRENT = "482913"
        const val NEW = "715264"
    }
}
