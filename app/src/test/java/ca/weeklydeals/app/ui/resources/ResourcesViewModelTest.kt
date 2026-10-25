package ca.weeklydeals.app.ui.resources

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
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
        assertEquals(UiText.Resource(R.string.hidden_could_not_refresh_check_your_connection_and_93c0), model.state.value.refreshMessage)
        coEvery { repository.refreshDefaults() } returns true
        model.refresh()
        advanceUntilIdle()
        assertEquals(UiText.Resource(R.string.hidden_directory_updated_services_are_saved_for_offline_7d21), model.state.value.refreshMessage)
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
        assertEquals(UiText.Resource(R.string.hidden_refresh_timed_out_saved_services_are_still_a3e6), model.state.value.refreshMessage)
    }
}