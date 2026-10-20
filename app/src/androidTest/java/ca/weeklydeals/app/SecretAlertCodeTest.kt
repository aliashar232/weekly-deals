package ca.weeklydeals.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.data.crypto.AlertCode
import ca.weeklydeals.app.data.crypto.AlertCodeSettings
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.location.LocationAccess
import ca.weeklydeals.app.data.location.LocationFix
import ca.weeklydeals.app.data.location.LocationSource
import ca.weeklydeals.app.data.location.SecretAlertTrigger
import ca.weeklydeals.app.data.outbox.OutboxDatabase
import ca.weeklydeals.app.data.outbox.OutboxQueue
import ca.weeklydeals.app.data.outbox.SosPayload
import ca.weeklydeals.app.data.outbox.entity.OutboxKind
import ca.weeklydeals.app.ui.auth.AuthViewModel
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tasks 12.1 and 12.2 on a device, with the real AndroidKeyStore: set the emergency alert code in
 * the real app's Settings, Exit, then type it in the cover search bar. The cover answers "No deals
 * found" as for any wrong code, the real app stays closed, and one SOS waits in the outbox
 * (22.3), which sends it when there is a connection. The Privacy PIN still opens the app.
 */
@RunWith(AndroidJUnit4::class)
class SecretAlertCodeTest {
    @get:Rule val ui = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.cacheDir, "alert-code-" + UUID.randomUUID()).apply { mkdirs() }
    private val outbox = Room.inMemoryDatabaseBuilder(context, OutboxDatabase::class.java).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After fun cleanUp() {
        scope.cancel()
        outbox.close()
        dir.deleteRecursively()
    }

    @Test fun theAlertCodeOnTheCoverQueuesAnSosAndShowsNothing() {
        val keyManager = KeyManager(context, gateFile = File(dir, KeyManager.GATE_FILE_NAME))
        keyManager.setUp(PIN)
        val alertCode = AlertCode(File(dir, AlertCode.FILE_NAME), keyManager.wrapKeys)
        val gate = PasscodeGate(keyManager, alertCode = alertCode)
        val settings = object : AlertCodeSettings {
            override suspend fun isSet() = alertCode.isSet()
            override suspend fun set(code: String): Boolean {
                if (keyManager.unlock(code) != null) return false
                alertCode.set(code)
                return true
            }
            override suspend fun clear() = alertCode.clear()
            override suspend fun isAlertCode(pin: String) = alertCode.matches(pin)
        }
        val trigger = SecretAlertTrigger(
            sos = { OutboxQueue({ outbox.outboxDao }, { "survivor-uid" }, schedule = {}) },
            source = object : LocationSource {
                override suspend fun currentFix(precise: Boolean) = LocationFix(53.5461, -113.4938, 12.0)
            },
            permissions = { LocationAccess.PRECISE },
        )
        val auth = AuthViewModel(AuthManager(UnavailableAuthRepository))
        ui.setContent {
            WeeklyDealsApp(
                authViewModel = auth,
                passcodeGate = gate,
                changePin = gate::changePin,
                alertCodeSettings = settings,
                onSecretAlert = { scope.launch { trigger.trigger() } },
            )
        }

        // 12.1: set the code in the real app's Settings. The PIN itself is refused first.
        search("#$PIN")
        waitForText("Your space")
        ui.onNodeWithTag("dashboardTabSettings").performClick()
        ui.onNodeWithTag("settingsAlertCode").performClick()
        waitForText("Status: off")
        enterCode(PIN)
        waitForTag("alertCodeError")
        enterCode(ALERT_CODE)
        waitForTag("alertCodeMessage")
        ui.onNodeWithTag("alertCodeStatus").assertTextEquals("Status: on")

        // 12.2: on the cover the code looks like any wrong code, and the SOS is queued.
        ui.onNodeWithTag("quickExitButton").performClick()
        ui.onNodeWithTag("grocerySearch").assertIsDisplayed()
        search("#$ALERT_CODE")
        waitForText("No deals found")
        assertTrue(ui.onAllNodesWithText("Your space").fetchSemanticsNodes().isEmpty())
        ui.waitUntil(WAIT_MS) { runBlocking { outbox.outboxDao.count() } == 1 }
        val item = runBlocking { outbox.outboxDao.nextBatch(Long.MAX_VALUE) }.single()
        assertEquals(OutboxKind.SOS, item.kind)
        assertEquals(53.5461, SosPayload.fromJson(item.payloadJson).reading!!.latitude, 0.0)

        // The Privacy PIN still opens the real app.
        search("#$PIN")
        waitForText("Your space")
    }

    private fun enterCode(code: String) {
        ui.onNodeWithTag("alertCode").performTextReplacement(code)
        ui.onNodeWithTag("alertCodeConfirm").performTextReplacement(code)
        // The intro and the keyboard can push the button below the fold.
        ui.onNodeWithTag("alertCodeSave").performScrollTo().performClick()
    }

    private fun search(text: String) {
        ui.onNodeWithTag("grocerySearch").performTextReplacement(text)
        ui.onNodeWithTag("submitSearch").performClick()
    }

    // The gate and the key checks run off the main thread, which Compose's idle check does not track.
    private fun waitForText(text: String) {
        ui.waitUntil(WAIT_MS) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForTag(tag: String) {
        try {
            ui.waitUntil(WAIT_MS) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            ui.onRoot().printToLog("SecretAlertCodeTest")
            throw e
        }
    }

    private companion object {
        const val PIN = "482913"
        const val ALERT_CODE = "246813"
        const val WAIT_MS = 30_000L
    }
}
