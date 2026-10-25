package ca.weeklydeals.app.ui.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EraseDataViewModelTest {
    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun `erase is never called for an invalid or incorrect PIN`() = runTest {
        var verified = 0
        var erased = 0
        val vm = EraseDataViewModel(verifyPin = { verified++; false }, eraseData = { erased++; true })
        vm.submit("123", true)
        assertEquals(EraseDataError.PIN_FORMAT, vm.state.value.error)
        vm.submit("123456", true)
        assertEquals(EraseDataError.WRONG_PIN, vm.state.value.error)
        assertEquals(1, verified)
        assertEquals(0, erased)
    }

    @Test fun `confirmation is required even with a correct PIN`() = runTest {
        var called = false
        val vm = EraseDataViewModel(verifyPin = { called = true; true }, eraseData = { called = true; true })
        vm.submit("123456", false)
        assertFalse(called)
        assertEquals(EraseDataState(), vm.state.value)
    }

    @Test fun `erase follows verification and duplicate taps are ignored`() = runTest {
        val release = CompletableDeferred<Boolean>()
        val order = mutableListOf<String>()
        val vm = EraseDataViewModel(verifyPin = { order += "verify"; release.await() }, eraseData = { order += "erase"; true })
        vm.submit("123456", true)
        vm.submit("123456", true)
        assertTrue(vm.state.value.busy)
        assertEquals(listOf("verify"), order)
        release.complete(true)
        assertEquals(listOf("verify", "erase"), order)
        assertEquals(true, vm.state.value.erased)
        vm.submit("123456", true)
        assertEquals(2, order.size)
    }

    @Test fun `failed verification leaves all data intact`() = runTest {
        var erased = false
        val vm = EraseDataViewModel(verifyPin = { throw IllegalStateException("unavailable") }, eraseData = { erased = true; true })
        vm.submit("123456", true)
        assertFalse(erased)
        assertEquals(EraseDataError.VERIFY_FAILED, vm.state.value.error)
    }

    @Test fun `partial eraser failure still signals that private screens must close`() = runTest {
        val vm = EraseDataViewModel(verifyPin = { true }, eraseData = { throw IllegalStateException("later cleanup failed") })
        vm.submit("123456", true)
        assertEquals(false, vm.state.value.erased)
        assertFalse(vm.state.value.busy)
    }
}
