package ca.weeklydeals.app.ui.securityevents

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.NoteRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

        repository = NoteRepository(db.noteDao)
        viewModel = SecurityEventsViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        db.close()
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
            .first { it.isNotEmpty() }

        assertEquals(2, securityEvents.size)
        assertEquals("Newer incident", securityEvents[0].title)
        assertEquals("Older incident", securityEvents[1].title)
    }
}