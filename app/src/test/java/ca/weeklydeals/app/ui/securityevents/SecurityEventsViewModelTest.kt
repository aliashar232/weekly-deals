package ca.weeklydeals.app.ui.securityevents

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.NoteRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityEventsViewModelTest {

    private lateinit var db: DealsDatabase
    private lateinit var repository: NoteRepository
    private lateinit var viewModel: SecurityEventsViewModel

    private var now = 1_000L
    private val store = androidx.lifecycle.ViewModelStore()
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            DealsDatabase::class.java
        )
            .allowMainThreadQueries()
            .build()

        repository = NoteRepository(db.noteDao) { now++ }
        viewModel = SecurityEventsViewModel(repository)
        store.put("events", viewModel)
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
        db.close()
    }

    @Test
    fun `failed cloud cleanup preserves entry and successful retry deletes it`() = runTest {
        val saved = repository.create(NoteType.SECURITY_EVENT, "Fictional", "Private test body")
        val serverConfirmed = CompletableDeferred<Unit>()
        var attempts = 0
        val guarded = SecurityEventsViewModel(repository) { id ->
            assertEquals(saved.id, id)
            if (++attempts == 1) error("Offline")
            serverConfirmed.await()
        }
        store.put("guarded", guarded)
        guarded.deleteEntry(saved.id)
        advanceUntilIdle()
        assertEquals(saved, repository.get(saved.id))
        assertEquals(UiText.Resource(R.string.entry_cloud_delete_failed), guarded.state.value.actionError)
        guarded.deleteEntry(saved.id)
        runCurrent()
        assertTrue(guarded.state.value.isSaving)
        serverConfirmed.complete(Unit)
        runCurrent()
        assertEquals(null, repository.observe(saved.id).first { it == null })
        assertEquals(2, attempts)
    }

    @Test
    fun `add security event creates a security event`() = runTest {
        viewModel.addSecurityEvent(
            title = "Test incident",
            body = "Security event details"
        )

        advanceUntilIdle()

        val storedNotes = repository.observeAll().first()

        assertEquals(1, storedNotes.size)
        assertEquals(NoteType.SECURITY_EVENT, storedNotes.first().type)
        assertEquals("Test incident", storedNotes.first().title)
        assertEquals("Security event details", storedNotes.first().body)
    }

    @Test
    fun `security events are separate from normal notes`() = runTest {
        repository.create(
            type = NoteType.NOTE,
            title = "Normal note",
            body = "Normal note body"
        )

        viewModel.addSecurityEvent(
            title = "Security incident",
            body = "Incident details"
        )

        advanceUntilIdle()

        val securityEvents = viewModel.securityEvents
            .first { it.isNotEmpty() }

        assertEquals(1, securityEvents.size)
        assertEquals(NoteType.SECURITY_EVENT, securityEvents.first().type)
        assertEquals("Security incident", securityEvents.first().title)

        assertFalse(
            securityEvents.any { it.type == NoteType.NOTE }
        )
    }

    @Test
    fun `security events are ordered newest first`() = runTest {
        repository.create(
            type = NoteType.SECURITY_EVENT,
            title = "Older incident",
            body = "Older details"
        )

        viewModel.addSecurityEvent(
            title = "Newer incident",
            body = "Newer details"
        )

        advanceUntilIdle()

        val securityEvents = viewModel.securityEvents
            .first { it.size == 2 }

        assertEquals(2, securityEvents.size)
        assertEquals("Newer incident", securityEvents[0].title)
        assertEquals("Older incident", securityEvents[1].title)
    }
    @Test
    fun `blank incident is rejected without creating a row`() = runTest {
        viewModel.addSecurityEvent("Title", "   ")
        advanceUntilIdle()
        assertEquals(0, repository.observeAll().first().size)
        assertEquals(UiText.Resource(R.string.hidden_add_some_details_before_saving_0f3f), viewModel.state.value.actionError)
    }

    @Test
    fun `editing preserves security event type and original timestamp`() = runTest {
        val event = repository.create(NoteType.SECURITY_EVENT, "Original", "Original details")
        viewModel.saveEntry(event.id, ca.weeklydeals.app.ui.dashboard.JournalEntryDraft(
            NoteType.NOTE, "Updated", "Updated details",
        ))
        advanceUntilIdle()
        viewModel.state.first { !it.isSaving }
        val updated = repository.get(event.id)!!
        assertEquals(NoteType.SECURITY_EVENT, updated.type)
        assertEquals(event.createdAt, updated.createdAt)
        assertEquals("Updated details", updated.body)
        assertEquals(1, viewModel.state.value.savedRevision)
    }

    @Test
    fun `save failure is recoverable and does not signal success`() = runTest {
        val failedRepository = io.mockk.mockk<NoteRepository>()
        io.mockk.every { failedRepository.observeAll() } returns kotlinx.coroutines.flow.flowOf(emptyList())
        io.mockk.coEvery { failedRepository.saveWithPhotos(any(), any(), any(), any(), any()) } throws IllegalStateException("unavailable")
        val failed = SecurityEventsViewModel(failedRepository)
        store.put("failed", failed)
        failed.addSecurityEvent("Test", "Keep this draft")
        advanceUntilIdle()
        assertFalse(failed.state.value.isSaving)
        assertEquals(0, failed.state.value.savedRevision)
        org.junit.Assert.assertNotNull(failed.state.value.actionError)
        io.mockk.coEvery { failedRepository.saveWithPhotos(any(), any(), any(), any(), any()) } returns
            ca.weeklydeals.app.data.local.entity.NoteEntity(
                "saved", NoteType.SECURITY_EVENT, "Test", "Keep this draft", 1, 1,
            )
        failed.addSecurityEvent("Test", "Keep this draft")
        advanceUntilIdle()
        assertEquals(1, failed.state.value.savedRevision)
        org.junit.Assert.assertNull(failed.state.value.actionError)
    }
}
