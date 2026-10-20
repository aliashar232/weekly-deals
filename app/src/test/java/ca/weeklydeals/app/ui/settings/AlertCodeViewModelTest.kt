package ca.weeklydeals.app.ui.settings

import ca.weeklydeals.app.data.crypto.AlertCodeSettings
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AlertCodeViewModelTest {

    private val settings = FakeSettings()
    private lateinit var viewModel: AlertCodeViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = AlertCodeViewModel(settings)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `it starts by reading whether a code is set`() = runTest {
        assertEquals(AlertCodeState(isSet = false), viewModel.state.value)
    }

    @Test
    fun `a valid code is saved and the status turns on`() = runTest {
        viewModel.save(CODE, CODE)

        assertEquals(AlertCodeState(isSet = true, message = AlertCodeMessages.SAVED), viewModel.state.value)
        assertEquals(CODE, settings.code)
    }

    @Test
    fun `the Privacy PIN is refused`() = runTest {
        settings.pin = CODE

        viewModel.save(CODE, CODE)

        assertEquals(AlertCodeMessages.SAME_AS_PIN, viewModel.state.value.error)
        assertNull(settings.code)
    }

    @Test
    fun `bad input is caught before anything is saved`() = runTest {
        viewModel.save("12345", "12345")
        assertEquals(AlertCodeMessages.FORMAT, viewModel.state.value.error)
        viewModel.save("12a456", "12a456")
        assertEquals(AlertCodeMessages.FORMAT, viewModel.state.value.error)
        viewModel.save(CODE, "135790")
        assertEquals(AlertCodeMessages.MISMATCH, viewModel.state.value.error)

        assertEquals(0, settings.saves)
    }

    @Test
    fun `turning it off clears the code`() = runTest {
        viewModel.save(CODE, CODE)

        viewModel.turnOff()

        assertEquals(AlertCodeState(isSet = false, message = AlertCodeMessages.CLEARED), viewModel.state.value)
        assertNull(settings.code)
    }

    @Test
    fun `a storage failure shows an error instead of crashing`() = runTest {
        settings.failure = IOException("disk full")

        viewModel.save(CODE, CODE)
        assertEquals(AlertCodeMessages.FAILED, viewModel.state.value.error)

        viewModel.turnOff()
        assertEquals(AlertCodeMessages.FAILED, viewModel.state.value.error)
    }

    @Test
    fun `refresh clears an old message`() = runTest {
        viewModel.save(CODE, CODE)

        viewModel.refresh()

        assertEquals(AlertCodeState(isSet = true), viewModel.state.value)
    }

    private class FakeSettings : AlertCodeSettings {
        var code: String? = null
        var pin = "482913"
        var saves = 0
        var failure: Exception? = null

        override suspend fun isSet() = code != null

        override suspend fun set(code: String): Boolean {
            failure?.let { throw it }
            saves++
            if (code == pin) return false
            this.code = code
            return true
        }

        override suspend fun clear() {
            failure?.let { throw it }
            code = null
        }

        override suspend fun isAlertCode(pin: String) = pin == code
    }

    private companion object {
        const val CODE = "246813"
    }
}
