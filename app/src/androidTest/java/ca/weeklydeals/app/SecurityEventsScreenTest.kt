package ca.weeklydeals.app

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.data.repository.NotePhotoInput
import java.io.ByteArrayOutputStream
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.securityevents.SecurityEventsViewModel
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SecurityEventsScreenTest {
    @get:Rule val ui = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val filename = "security-events-test-${UUID.randomUUID()}.db"
    private val key = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
    private lateinit var db: DealsDatabase
    private lateinit var repository: NoteRepository
    private val store = ViewModelStore()
    private var time = 1_000L

    private fun openStore(): DealsDatabase =
        Room.databaseBuilder(context, DealsDatabase::class.java, filename)
            .openHelperFactory(SupportOpenHelperFactory(key)).build()

    @Before fun setUp() {
        System.loadLibrary("sqlcipher")
        db = openStore()
        repository = NoteRepository(db.noteDao) { time++ }
    }

    @After fun tearDown() {
        ui.runOnIdle { store.clear() }
        db.close()
        key.fill(0)
        context.deleteDatabase(filename)
    }

    private fun showDashboard(confirmCloudDeletion: (suspend (String) -> Unit)? = null) {
        lateinit var viewModel: SecurityEventsViewModel
        ui.runOnIdle {
            viewModel = SecurityEventsViewModel(repository, confirmCloudDeletion)
            store.put("events", viewModel)
        }
        ui.setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            WeeklyDealsTheme {
                DashboardScreen(
                    onQuickExit = {}, notesIncidentsState = state,
                    onRetryNotes = viewModel::retry,
                    onSaveJournalEntry = viewModel::saveEntry,
                    onDeleteJournalEntry = viewModel::deleteEntry,
                    onViewJournalPhoto = viewModel::openPhoto,
                    onDismissJournalPhoto = viewModel::closePhotoPreview,
                )
            }
        }
        // The tile list is lazy, so scroll it until the tile exists (#38/#41 added tiles above it).
        ui.onNodeWithTag("dashboardTabRecords").performClick()
        ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText("Notes & incidents"))
        ui.onNodeWithText("Notes & incidents").performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("notesLoading").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun failedCleanupKeepsTheEntryAndRetryRemovesIt() {
        val note = runBlocking { repository.create(NoteType.NOTE, "Test journal entry", "Fictional note") }
        var attempts = 0
        showDashboard { if (++attempts == 1) error("Test offline failure") }
        fun delete() {
            ui.onNodeWithTag("deleteJournalEntry_${note.id}").performScrollTo().performClick()
            ui.onNodeWithTag("confirmDeleteJournalEntry").performClick()
        }
        delete()
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("journalDeletionFailed").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("journalDeletionFailed").performScrollTo().assertIsDisplayed()
        assertNotNull(runBlocking { repository.get(note.id) })
        delete()
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("journalEntry_${note.id}").fetchSemanticsNodes().isEmpty() }
        assertNull(runBlocking { repository.get(note.id) })
    }

    @Test fun logIncidentAndReopenEncryptedStore() {
        runBlocking { repository.create(NoteType.NOTE, "General note", "Personal reminder") }
        showDashboard()
        ui.onNodeWithText("General note").assertExists()
        ui.onNodeWithTag("journalFilterIncidents").performScrollTo().performClick()
        ui.onNodeWithText("General note").assertDoesNotExist()
        ui.onNodeWithText("No incidents recorded").assertExists()
        ui.onNodeWithTag("newIncidentReport").performScrollTo().performClick()
        ui.onNodeWithTag("saveJournalEntry").performClick()
        ui.onNodeWithText("Add some details before saving.").assertExists()
        ui.onNodeWithTag("journalTitle").performTextInput("Demo incident")
        ui.onNodeWithTag("journalBody").performTextInput("Fictional incident details: when, where, and what happened.")
        ui.onNodeWithTag("saveJournalEntry").performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("journalBody").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithText("Demo incident").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("General note").assertDoesNotExist()
        ui.onNodeWithTag("journalFilterNotes").performScrollTo().performClick()
        ui.onNodeWithText("General note").assertExists()
        ui.onNodeWithText("Demo incident").assertDoesNotExist()
        ui.runOnIdle { store.clear() }
        db.close()
        db = openStore()
        val stored = runBlocking { NoteRepository(db.noteDao).observeAll().first() }
        assertEquals(2, stored.size)
        assertEquals("Demo incident", stored.first().title)
        assertEquals(NoteType.SECURITY_EVENT, stored.first().type)
        assertEquals("General note", stored.last().title)
    }

    @Test fun securityEventsDisplayNewestFirstAndKeepNotesSeparate() {
        runBlocking {
            repository.create(NoteType.SECURITY_EVENT, "Older incident", "Older details")
            repository.create(NoteType.NOTE, "General note", "Reminder")
            repository.create(NoteType.SECURITY_EVENT, "Newer incident", "Newer details")
        }
        showDashboard()
        ui.onNodeWithTag("journalFilterIncidents").performScrollTo().performClick()
        ui.onNodeWithText("General note").assertDoesNotExist()
        val newer = ui.onNodeWithText("Newer incident").fetchSemanticsNode().boundsInRoot.top
        val older = ui.onNodeWithText("Older incident").fetchSemanticsNode().boundsInRoot.top
        assertTrue("Latest incident should appear first", newer < older)
        ui.onNodeWithText("Quick Exit").assertIsDisplayed().assertHasClickAction()
    }

    @Test fun attachedPhotoCanBeOpenedFromTheEncryptedPrivateStore() {
        val bytes = ByteArrayOutputStream().use { output ->
            Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
                compress(Bitmap.CompressFormat.JPEG, 90, output)
                recycle()
            }
            output.toByteArray()
        }
        val note = runBlocking {
            repository.saveWithPhotos(
                id = null,
                type = NoteType.NOTE,
                title = "Note with photo",
                body = "Private photo details",
                photos = listOf(NotePhotoInput("photo-demo", NoteRepository.JPEG_MIME_TYPE, bytes)),
            )
        }

        showDashboard()
        ui.onNodeWithText("Note with photo").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("1 photo attached").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("viewJournalPhoto_photo-demo").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Attached photo preview").assertExists()
        val metadata = runBlocking { repository.observePhotoMetadata().first() }
        assertEquals(note.id, metadata.single().noteId)
    }
}
