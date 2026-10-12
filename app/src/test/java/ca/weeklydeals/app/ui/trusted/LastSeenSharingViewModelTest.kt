package ca.weeklydeals.app.ui.trusted

import androidx.lifecycle.ViewModelStore
import ca.weeklydeals.app.data.trusted.LastSeenSharingGateway
import io.mockk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class LastSeenSharingViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    private lateinit var gateway: LastSeenSharingGateway
    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        gateway = mockk()
        coEvery { gateway.isEnabled() } returns false
        coEvery { gateway.setEnabled(any()) } just Runs
    }
    @After fun close() { store.clear(); Dispatchers.resetMain() }
    private fun model() = LastSeenSharingViewModel(gateway).also { store.put("lastSeen", it) }

    @Test fun showsOffWhileLoadingThenReflectsGateway() = runTest {
        coEvery { gateway.isEnabled() } returns true
        val model = model()
        assertFalse(model.state.value.enabled)
        assertTrue(model.state.value.loading)
        advanceUntilIdle()
        assertTrue(model.state.value.enabled)
        assertFalse(model.state.value.loading)
        assertNull(model.state.value.error)
    }

    @Test fun loadFailureStaysOffWithError() = runTest {
        coEvery { gateway.isEnabled() } throws IllegalStateException("Offline")
        val model = model()
        advanceUntilIdle()
        assertFalse(model.state.value.enabled)
        assertFalse(model.state.value.loading)
        assertNotNull(model.state.value.error)
    }

    @Test fun toggleIsOptimistic() = runTest {
        val serverReply = CompletableDeferred<Unit>()
        coEvery { gateway.setEnabled(true) } coAnswers { serverReply.await() }
        val model = model()
        advanceUntilIdle()
        model.setEnabled(true)
        runCurrent()
        assertTrue(model.state.value.enabled)
        assertTrue(model.state.value.saving)
        serverReply.complete(Unit)
        advanceUntilIdle()
        assertTrue(model.state.value.enabled)
        assertFalse(model.state.value.saving)
        assertNull(model.state.value.error)
        coVerify(exactly = 1) { gateway.setEnabled(true) }
    }

    @Test fun toggleRollsBackOnFailure() = runTest {
        coEvery { gateway.isEnabled() } returns true
        coEvery { gateway.setEnabled(false) } throws IllegalStateException("Offline")
        val model = model()
        advanceUntilIdle()
        model.setEnabled(false)
        assertFalse(model.state.value.enabled)
        advanceUntilIdle()
        assertTrue(model.state.value.enabled)
        assertFalse(model.state.value.saving)
        assertNotNull(model.state.value.error)
    }

    @Test fun ignoresToggleWhileLoading() = runTest {
        val model = model()
        model.setEnabled(true)
        advanceUntilIdle()
        assertFalse(model.state.value.enabled)
        coVerify(exactly = 0) { gateway.setEnabled(any()) }
    }
}
