package ca.weeklydeals.app.ui.resources

import androidx.lifecycle.ViewModelStore
import ca.weeklydeals.app.data.repository.ResourceRepository
import io.mockk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class ResourcesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    private lateinit var repository: ResourceRepository

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository = mockk()
        every { repository.observeAll() } returns flowOf(ResourceRepository.DEFAULTS)
        coEvery { repository.seedDefaults() } returns 0
        coEvery { repository.refreshDefaults() } returns true
    }

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun model() = ResourcesViewModel(repository).also { store.put("resources", it) }

    @Test fun failedRefreshStillShowsOfflineServicesAndCanRetry() = runTest {
        coEvery { repository.refreshDefaults() } throws IllegalStateException("Offline")
        val model = model()
        advanceUntilIdle()
        assertEquals(ResourceRepository.DEFAULTS, model.state.value.resources)
        assertFalse(model.state.value.isLoading)
        assertFalse(model.state.value.isRefreshing)
        assertTrue(model.state.value.refreshMessage!!.contains("Saved services remain available"))
        coEvery { repository.refreshDefaults() } returns true
        model.refresh()
        advanceUntilIdle()
        assertTrue(model.state.value.refreshMessage!!.contains("Directory updated"))
    }

    @Test fun refreshIsNotDuplicatedWhileRequestIsPending() = runTest {
        val response = CompletableDeferred<Boolean>()
        coEvery { repository.refreshDefaults() } coAnswers { response.await() }
        val model = model()
        runCurrent()
        model.refresh()
        model.refresh()
        coVerify(exactly = 1) { repository.refreshDefaults() }
        response.complete(true)
        advanceUntilIdle()
        assertFalse(model.state.value.isRefreshing)
    }

    @Test fun timeoutKeepsCacheAndUnlocksRefreshButton() = runTest {
        coEvery { repository.refreshDefaults() } coAnswers { awaitCancellation() }
        val model = model()
        advanceTimeBy(15_001)
        runCurrent()
        assertFalse(model.state.value.isRefreshing)
        assertEquals(ResourceRepository.DEFAULTS, model.state.value.resources)
        assertTrue(model.state.value.refreshMessage!!.contains("timed out"))
    }
}