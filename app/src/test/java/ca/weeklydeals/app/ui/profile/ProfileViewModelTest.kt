package ca.weeklydeals.app.ui.profile

import androidx.lifecycle.ViewModelStore
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.local.entity.ProfileEntity
import ca.weeklydeals.app.data.remote.ProfileSharing
import ca.weeklydeals.app.data.remote.SharedProfile
import ca.weeklydeals.app.data.repository.ProfileRepository
import io.mockk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    private lateinit var repository: ProfileRepository
    private lateinit var sharing: ProfileSharing
    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        repository = mockk()
        sharing = mockk()
        coEvery { repository.get() } returns ProfileEntity()
        every { repository.sharedProjection(any()) } answers {
            val profile = firstArg<ProfileEntity>()
            mapOf("situationSummary" to profile.situationSummary).filterKeys { it in profile.sharedFields }
        }
        coEvery { repository.update(any(), any(), any(), any(), any()) } coAnswers {
            ProfileEntity(situationSummary = firstArg(), documentsToGather = secondArg(),
                medicalInfo = thirdArg(), sharedFields = arg(3), emergencyAddress = arg<String?>(4).orEmpty())
        }
        coEvery { sharing.publish(any()) } just Runs
    }
    @After fun close() { store.clear(); Dispatchers.resetMain() }
    private fun model(role: Role) = ProfileViewModel(repository, sharing) { role }.also { store.put("profile", it) }

    @Test fun saveUploadsOnlySelectedFields() = runTest {
        val model = model(Role.SURVIVOR)
        advanceUntilIdle()
        model.save(ProfileEntity(situationSummary = "Shared", medicalInfo = "PRIVATE",
            sharedFields = setOf("situationSummary")))
        advanceUntilIdle()
        coVerify { sharing.publish(mapOf("situationSummary" to "Shared")) }
        assertFalse(model.state.value.pendingPublish)
    }
    @Test fun offlineSaveRetainsLocalProfileAndCanRetryRevocation() = runTest {
        val model = model(Role.SURVIVOR)
        advanceUntilIdle()
        coEvery { sharing.publish(any()) } throws IllegalStateException("Offline")
        model.save(ProfileEntity(medicalInfo = "PRIVATE"))
        advanceUntilIdle()
        assertEquals("PRIVATE", model.state.value.profile.medicalInfo)
        assertTrue(model.state.value.pendingPublish)
        coEvery { repository.get() } returns model.state.value.profile
        coEvery { sharing.publish(any()) } just Runs
        model.retryPublish()
        advanceUntilIdle()
        assertFalse(model.state.value.pendingPublish)
        coVerify { sharing.publish(emptyMap()) }
    }
    @Test fun trustedRefreshDoesNotKeepStaleSharedDataOnFailure() = runTest {
        coEvery { sharing.loadShared() } returns listOf(SharedProfile("owner", mapOf("situationSummary" to "Shared")))
        val model = model(Role.TRUSTED)
        advanceUntilIdle()
        assertEquals(1, model.state.value.shared.size)
        model.save(ProfileEntity(situationSummary = "Not allowed"))
        coVerify(exactly = 0) { repository.update(any(), any(), any(), any(), any()) }
        coEvery { sharing.loadShared() } throws IllegalStateException("Offline")
        model.reload()
        advanceUntilIdle()
        assertTrue(model.state.value.shared.isEmpty())
        assertNotNull(model.state.value.error)
    }

    @Test fun accountLookupTimeoutStillLoadsLocalProfile() = runTest {
        coEvery { repository.get() } returns ProfileEntity(situationSummary = "Offline saved")
        val model = ProfileViewModel(repository, sharing) { awaitCancellation() }.also { store.put("profile", it) }
        advanceTimeBy(15_001)
        runCurrent()
        assertEquals("Offline saved", model.state.value.profile.situationSummary)
        assertFalse(model.state.value.loading)
        assertFalse(model.state.value.busy)
        assertNotNull(model.state.value.error)
    }

    @Test fun freshInstallDoesNotDeleteAnExistingRemoteProfileOnOpen() = runTest {
        coEvery { repository.get() } returns null
        val model = model(Role.SURVIVOR)
        advanceUntilIdle()
        assertFalse(model.state.value.loading)
        coVerify(exactly = 0) { sharing.publish(any()) }
    }
}
