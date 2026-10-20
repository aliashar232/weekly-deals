package ca.weeklydeals.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.data.crypto.GateResult
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.repository.UnlockHistoryRepository
import ca.weeklydeals.app.ui.auth.AuthViewModel
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Demo test 42.3 on a real device, with the real AndroidKeyStore and SQLCipher: change the
 * Privacy PIN in the real app's Settings, exit, and only the new code opens it. Then the stored
 * data is checked: a change keeps it readable, a forgotten-PIN reset erases it.
 */
@RunWith(AndroidJUnit4::class)
class ChangePasscodeTest {
    @get:Rule val ui = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.cacheDir, "change-pin-" + UUID.randomUUID()).apply { mkdirs() }
    private val dbName = "change-pin-${UUID.randomUUID()}.db"
    private val keyManager = KeyManager(context, gateFile = File(dir, KeyManager.GATE_FILE_NAME))

    @After fun cleanUp() {
        context.deleteDatabase(dbName)
        dir.deleteRecursively()
    }

    @Test fun changeThePinInSettingsThenOnlyTheNewCodeOpensTheApp() {
        keyManager.setUp(OLD_PIN)
        val gate = PasscodeGate(keyManager)
        val auth = AuthViewModel(AuthManager(UnavailableAuthRepository))
        ui.setContent {
            WeeklyDealsApp(authViewModel = auth, passcodeGate = gate, changePin = gate::changePin)
        }

        search("#$OLD_PIN")
        waitForText("Your space")
        ui.onNodeWithTag("dashboardTabSettings").performClick()
        ui.onNodeWithTag("settingsChangePin").performClick()
        ui.onNodeWithTag("currentPin").performTextReplacement(OLD_PIN)
        ui.onNodeWithTag("newPin").performTextReplacement(NEW_PIN)
        ui.onNodeWithTag("confirmPin").performTextReplacement(NEW_PIN)
        ui.onNodeWithTag("pinSubmit").performClick()
        ui.waitUntil(GATE_TIMEOUT_MS) { ui.onAllNodesWithTag("pinDone").fetchSemanticsNodes().isNotEmpty() }

        // "Log out": Exit back to the cover.
        ui.onNodeWithTag("quickExitButton").performClick()
        ui.onNodeWithTag("grocerySearch").assertIsDisplayed()

        search("#$OLD_PIN")
        waitForText("No deals found")
        assertTrue(ui.onAllNodesWithText("Your space").fetchSemanticsNodes().isEmpty())

        search("#$NEW_PIN")
        waitForText("Your space")
    }

    @Test fun aChangeKeepsTheDataAndAResetErasesIt() = runBlocking {
        keyManager.setUp(OLD_PIN)
        val gate = PasscodeGate(keyManager, wait = {})

        withDatabase(gate, "#$OLD_PIN") { history -> history.recordUnlock(failedAt = emptyList()) }

        assertTrue(gate.changePin(OLD_PIN, NEW_PIN))
        assertEquals(GateResult.Rejected, gate.submit("#$OLD_PIN"))
        // Same key under the new PIN: the row written before the change is still readable.
        withDatabase(gate, "#$NEW_PIN") { history -> assertEquals(1, history.observeRecent().first().size) }

        gate.reset(RESET_PIN) { context.deleteDatabase(dbName) }

        assertEquals(GateResult.Rejected, gate.submit("#$NEW_PIN"))
        withDatabase(gate, "#$RESET_PIN") { history -> assertEquals(0, history.observeRecent().first().size) }
    }

    /** Unlocks with [code], opens the store like `AppContainer.unlock`, runs [block], then locks. */
    private suspend fun withDatabase(gate: PasscodeGate, code: String, block: suspend (UnlockHistoryRepository) -> Unit) {
        val unlocked = gate.submit(code)
        assertTrue(unlocked is GateResult.Unlocked)
        val db = DealsDatabase.open(context, (unlocked as GateResult.Unlocked).key, dbName)
        try {
            block(UnlockHistoryRepository(db.unlockAttemptDao))
        } finally {
            db.close()
        }
    }

    private fun search(text: String) {
        ui.onNodeWithTag("grocerySearch").performTextReplacement(text)
        ui.onNodeWithTag("submitSearch").performClick()
    }

    // The gate decides off the main thread, which Compose's idle check does not track.
    private fun waitForText(text: String) {
        ui.waitUntil(GATE_TIMEOUT_MS) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private companion object {
        const val OLD_PIN = "482913"
        const val NEW_PIN = "715264"
        const val RESET_PIN = "260381"
        const val GATE_TIMEOUT_MS = 30_000L
    }
}
