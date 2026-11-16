package ca.weeklydeals.app.ui.resources

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.lifecycle.ViewModelStore
import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.local.entity.ResourceEntity
import ca.weeklydeals.app.data.local.entity.ResourceSource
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
        every { repository.observePersonal() } returns flowOf(emptyList())
        every { repository.observeDirectory() } returns flowOf(ResourceRepository.DEFAULTS)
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
        assertEquals(ResourceRepository.DEFAULTS, model.state.value.directory)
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
        assertEquals(ResourceRepository.DEFAULTS, model.state.value.directory)
        assertEquals(UiText.Resource(R.string.hidden_refresh_timed_out_saved_services_are_still_a3e6), model.state.value.refreshMessage)
    }

    // ── Backlog #25.2: personal vs. directory partition ───────────────────────────────────────

    private val userRow = ResourceEntity(
        id = "user-test",
        name = "My Local Shelter",
        category = ResourceCategory.SHELTER,
        phone = "780-555-0001",
        source = ResourceSource.USER,
    )

    @Test fun personalAndDirectoryRowsArePartitionedInState() = runTest {
        every { repository.observePersonal() } returns flowOf(listOf(userRow))
        every { repository.observeDirectory() } returns flowOf(ResourceRepository.DEFAULTS)
        val model = model()
        advanceUntilIdle()
        assertEquals(listOf(userRow), model.state.value.personal)
        assertEquals(ResourceRepository.DEFAULTS, model.state.value.directory)
        // combined resources accessor stays consistent
        assertTrue(model.state.value.resources.containsAll(listOf(userRow)))
        assertTrue(model.state.value.resources.containsAll(ResourceRepository.DEFAULTS))
    }

    @Test fun emptyPersonalSectionShowsNoUserRows() = runTest {
        every { repository.observePersonal() } returns flowOf(emptyList())
        every { repository.observeDirectory() } returns flowOf(ResourceRepository.DEFAULTS)
        val model = model()
        advanceUntilIdle()
        assertTrue(model.state.value.personal.isEmpty())
        assertEquals(ResourceRepository.DEFAULTS, model.state.value.directory)
    }
}