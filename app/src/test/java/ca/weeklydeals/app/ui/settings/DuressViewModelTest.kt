package ca.weeklydeals.app.ui.settings

import ca.weeklydeals.app.data.crypto.DuressConfig
import ca.weeklydeals.app.data.crypto.DuressSetResult
import ca.weeklydeals.app.data.crypto.DuressSettings
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DuressViewModelTest {

    private val settings = FakeSettings()
    private lateinit var viewModel: DuressViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = DuressViewModel(settings)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `it starts by reading the saved state`() = runTest {
        assertEquals(false, viewModel.state.value.isSet)
        assertFalse(viewModel.state.value.silentAlert)
    }

    @Test
    fun `a valid PIN is saved`() = runTest {
        viewModel.save(PIN, PIN)

        assertEquals(true, viewModel.state.value.isSet)
        assertNotNull(viewModel.state.value.message)
        assertEquals(PIN, settings.pin)
    }

    @Test
    fun `a PIN that is not six digits or does not match is refused and nothing is saved`() = runTest {
        viewModel.save("123", "123")
        assertNotNull(viewModel.state.value.error)
        viewModel.save(PIN, "111111")
        assertNotNull(viewModel.state.value.error)
        viewModel.save("12345a", "12345a")
        assertNotNull(viewModel.state.value.error)

        assertNull(settings.pin)
    }

    @Test
    fun `the Privacy PIN and the alert code are refused`() = runTest {
        settings.nextResult = DuressSetResult.SameAsPrivacyPin
        viewModel.save(PIN, PIN)
        assertNotNull(viewModel.state.value.error)
        assertEquals(false, viewModel.state.value.isSet)

        settings.nextResult = DuressSetResult.SameAsAlertCode
        viewModel.save(PIN, PIN)
        assertNotNull(viewModel.state.value.error)
        assertEquals(false, viewModel.state.value.isSet)
    }

    @Test
    fun `a storage failure shows an error and never throws`() = runTest {
        settings.fail = true

        viewModel.save(PIN, PIN)

        assertNotNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.busy)
    }

    @Test
    fun `turning it off removes the PIN`() = runTest {
        viewModel.save(PIN, PIN)

        viewModel.turnOff()

        assertEquals(false, viewModel.state.value.isSet)
        assertNull(settings.pin)
    }

    @Test
    fun `the silent alert is off by default and saves when switched`() = runTest {
        viewModel.setSilentAlert(true)

        assertTrue(viewModel.state.value.silentAlert)
        assertTrue(settings.config.silentAlert)

        viewModel.setSilentAlert(false)
        assertFalse(settings.config.silentAlert)
    }

    @Test
    fun `a failed silent alert save puts the switch back`() = runTest {
        settings.fail = true

        viewModel.setSilentAlert(true)

        assertFalse(viewModel.state.value.silentAlert)
        assertNotNull(viewModel.state.value.error)
    }

    @Test
    fun `decoy names are saved tidied and keep the silent alert option`() = runTest {
        viewModel.setSilentAlert(true)

        viewModel.saveDecoy(listOf(" Mom ", ""), listOf("Gift ideas", "", "Book list"))

        assertEquals(DuressConfig(true, listOf("Mom"), listOf("Gift ideas", "Book list")), settings.config)
        assertNotNull(viewModel.state.value.message)
    }

    private class FakeSettings : DuressSettings {
        var pin: String? = null
        var config = DuressConfig()
        var fail = false
        var nextResult = DuressSetResult.Saved

        override suspend fun isSet() = pin != null

        override suspend fun set(pin: String): DuressSetResult {
            if (fail) throw IOException("disk")
            if (nextResult == DuressSetResult.Saved) this.pin = pin
            return nextResult.also { nextResult = DuressSetResult.Saved }
        }

        override suspend fun clear() {
            pin = null
        }

        override suspend fun config() = config

        override suspend fun saveConfig(config: DuressConfig): Boolean {
            if (fail) throw IOException("disk")
            this.config = config
            return true
        }
    }

    private companion object {
        const val PIN = "135790"
    }
}
