package ca.weeklydeals.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.core.AutoLock
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.ui.auth.AuthViewModel
import java.io.File
import java.util.UUID
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Demo test 14.2: left idle, the survivor's real app returns to the cover, locks the encrypted
 * storage, and needs the passcode again. The app uses a 60 s timeout; this test shortens it so
 * the suite stays fast. The countdown itself is covered by `AutoLockTest` in the unit tests.
 */
@RunWith(AndroidJUnit4::class)
class AutoLockTest {
    @get:Rule val ui = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.cacheDir, "auto-lock-" + UUID.randomUUID()).apply { mkdirs() }
    private val scope = MainScope()
    private val autoLock = AutoLock(scope, timeoutMillis = SHORT_TIMEOUT_MS)
    private var locks = 0

    @After fun cleanUp() {
        scope.cancel()
        dir.deleteRecursively()
    }

    @Test fun idleRealAppReturnsToTheCoverAndNeedsThePasscodeAgain() {
        val keyManager = KeyManager(context, gateFile = File(dir, KeyManager.GATE_FILE_NAME))
        keyManager.setUp("482913")
        val auth = AuthViewModel(AuthManager(UnavailableAuthRepository))

        ui.setContent {
            WeeklyDealsApp(
                authViewModel = auth,
                registerAutoLock = { exit -> if (exit != null) autoLock.start(exit) else autoLock.stop() },
                passcodeGate = PasscodeGate(keyManager),
                onLock = { locks++ },
            )
        }

        unlock()
        val locksBeforeIdle = locks

        // No touch or typing: the real app goes back to the cover on its own.
        ui.waitUntil(IDLE_WAIT_MS) { ui.onAllNodesWithText("Your space").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("grocerySearch").assertIsDisplayed()
        assertEquals(locksBeforeIdle + 1, locks)

        // Waiting on the cover does nothing more: the lock only runs inside the real app.
        Thread.sleep(SHORT_TIMEOUT_MS * 2)
        ui.waitForIdle()
        assertEquals(locksBeforeIdle + 1, locks)

        // The passcode is needed again, and still works.
        unlock()
    }

    private fun unlock() {
        ui.onNodeWithTag("grocerySearch").performTextReplacement("#482913")
        ui.onNodeWithTag("submitSearch").performClick()
        // The gate decides off the main thread, which Compose's idle check does not track.
        ui.waitUntil(GATE_TIMEOUT_MS) { ui.onAllNodesWithText("Your space").fetchSemanticsNodes().isNotEmpty() }
    }

    private companion object {
        const val SHORT_TIMEOUT_MS = 2_000L
        const val IDLE_WAIT_MS = 10_000L
        const val GATE_TIMEOUT_MS = 15_000L
    }
}
