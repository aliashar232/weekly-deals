package ca.weeklydeals.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.MessageRepository
import ca.weeklydeals.app.ui.auth.AuthViewModel
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Quick Exit closes the database at once, while the dashboard's effects are only cancelled on
 * the next recomposition. A query caught in that gap fails with "Database is closed" and must
 * not crash the app (design doc 3.1.1). A database closed before the dashboard opens makes
 * that race deterministic.
 */
@RunWith(AndroidJUnit4::class)
class QuickExitLockRaceTest {
    @get:Rule val ui = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.cacheDir, "quick-exit-" + UUID.randomUUID()).apply { mkdirs() }

    @After fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test fun dashboardSurvivesTheDatabaseClosingUnderIt() {
        val keyManager = KeyManager(context, gateFile = File(dir, KeyManager.GATE_FILE_NAME))
        keyManager.setUp("482913")
        val closed = Room.inMemoryDatabaseBuilder(context, DealsDatabase::class.java).build()
        closed.close()
        val messages = MessageRepository(closed.conversationDao, closed.messageDao)
        val contacts = ContactRepository(closed.contactDao)
        val auth = AuthViewModel(AuthManager(UnavailableAuthRepository))

        ui.setContent {
            WeeklyDealsApp(
                authViewModel = auth,
                passcodeGate = PasscodeGate(keyManager),
                getMessageRepository = { messages },
                getContactRepository = { contacts },
            )
        }
        ui.onNodeWithTag("grocerySearch").performTextReplacement("#482913")
        ui.onNodeWithTag("submitSearch").performClick()
        // The gate decides off the main thread, which Compose's idle check does not track.
        ui.waitUntil(GATE_TIMEOUT_MS) { ui.onAllNodesWithText("Your space").fetchSemanticsNodes().isNotEmpty() }
        ui.waitForIdle()
        ui.onNodeWithText("Your space").assertIsDisplayed()
    }

    private companion object {
        const val GATE_TIMEOUT_MS = 15_000L
    }
}
