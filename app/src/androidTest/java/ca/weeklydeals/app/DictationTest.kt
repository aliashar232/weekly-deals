package ca.weeklydeals.app

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.repository.PreparationRepository
import ca.weeklydeals.app.data.speech.AndroidSpeechDictation
import ca.weeklydeals.app.data.speech.DictationFailure
import ca.weeklydeals.app.data.speech.DictationListener
import ca.weeklydeals.app.data.speech.SpeechDictation
import ca.weeklydeals.app.ui.auth.AuthViewModel
import ca.weeklydeals.app.ui.components.DictationViewModel
import ca.weeklydeals.app.ui.components.LocalDictation
import ca.weeklydeals.app.ui.dashboard.ChatScreen
import ca.weeklydeals.app.ui.dashboard.ChatUiState
import ca.weeklydeals.app.ui.preparation.SafetyPlanLinks
import ca.weeklydeals.app.ui.preparation.SafetyPlanRoute
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.io.File
import java.nio.file.Files
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.crypto.KeyGenerator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The mic flow with a scripted recognizer: no real audio, so it runs on any device or emulator. */
internal class ScriptedDictation(private val available: Boolean = true) : SpeechDictation {
    var listener: DictationListener? = null
    var cancels = 0
    var stops = 0
    var running = false

    override fun isAvailable() = available

    override fun start(languageTag: String, listener: DictationListener) {
        this.listener = listener
        running = true
    }

    override fun stop() {
        stops++
    }

    override fun cancel() {
        cancels++
        running = false
    }
}

/** Demo tests for 49.1 to 49.4 (design doc 3.2.9, 3.2.11). */
@RunWith(AndroidJUnit4::class)
class DictationTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val mic = "dictate_chat_null"

    private fun showChat(speech: SpeechDictation, sent: MutableList<String> = mutableListOf()): DictationViewModel {
        val model = DictationViewModel(speech)
        ui.setContent {
            WeeklyDealsTheme {
                CompositionLocalProvider(LocalDictation provides model) {
                    ChatScreen(ChatUiState(canSend = true), onSendMessage = sent::add)
                }
            }
        }
        return model
    }

    @Test fun dictateEditAndSendAMessage() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        val speech = ScriptedDictation()
        val sent = mutableListOf<String>()
        showChat(speech, sent)
        ui.onNodeWithTag("chatMessageInput").performTextInput("Hello")

        ui.onNodeWithTag(mic).performClick()
        ui.waitForIdle()
        assertTrue(speech.running)
        ui.onNodeWithText(context.getString(R.string.dictation_listening)).assertIsDisplayed()

        ui.runOnIdle { speech.listener!!.onPartial("I am") }
        ui.waitForIdle()
        ui.onNodeWithTag("chatMessageInput").assertTextContains("Hello I am")
        ui.onNodeWithTag("chatSendButton").assertIsNotEnabled()

        ui.onNodeWithTag(mic).performClick()
        ui.waitForIdle()
        assertEquals("The stop button must stop the recognizer", 1, speech.stops)
        ui.runOnIdle { speech.listener!!.onFinal("I am safe") }
        ui.waitForIdle()
        ui.onNodeWithTag("chatMessageInput").assertTextContains("Hello I am safe")
        assertEquals(0, ui.onAllNodesWithTag("dictationStatus_chat_null").fetchSemanticsNodes().size)

        ui.onNodeWithTag("chatMessageInput").performTextReplacement("Hello I am safe now")
        ui.onNodeWithTag("chatSendButton").assertIsEnabled().performClick()
        ui.runOnIdle { assertEquals(listOf("Hello I am safe now"), sent) }
    }

    @Test fun safetyPlanFieldsTakeDictationAndSave() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        val filename = "dictation-test-${UUID.randomUUID()}.db"
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val db = DealsDatabase.open(context, key, filename)
        try {
            val speech = ScriptedDictation()
            val model = DictationViewModel(speech)
            ui.setContent {
                WeeklyDealsTheme {
                    CompositionLocalProvider(LocalDictation provides model) {
                        SafetyPlanRoute(PreparationRepository(db.preparationDao), null, SafetyPlanLinks())
                    }
                }
            }
            ui.waitUntil(10_000) { ui.onAllNodesWithTag("planNext").fetchSemanticsNodes().isNotEmpty() }
            repeat(2) { ui.onNodeWithTag("planNext").performScrollTo().performClick() }
            ui.waitUntil(10_000) { ui.onAllNodesWithTag("dictate_planSafePlace").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("dictate_planSafePlace").performScrollTo().performClick()
            ui.waitForIdle()
            ui.runOnIdle { speech.listener!!.onFinal("Test destination") }
            ui.waitForIdle()
            ui.onNodeWithTag("planSafePlace").assertTextContains("Test destination")
            ui.waitUntil(10_000) { runBlocking { db.preparationDao.observePlan().first()?.safePlace == "Test destination" } }
        } finally {
            db.close()
            context.deleteDatabase(filename)
            key.fill(0)
        }
    }

    @Test fun noOnDeviceRecognizerMeansNoMicButton() {
        showChat(ScriptedDictation(available = false))
        ui.onNodeWithTag("chatMessageInput").assertIsDisplayed()
        assertEquals(0, ui.onAllNodesWithTag(mic).fetchSemanticsNodes().size)
    }

    @Test fun aRefusedMicrophoneExplainsHowToAllowItAndTypingStillWorks() {
        val model = showChat(ScriptedDictation())
        ui.runOnIdle { model.permissionDenied("chat_null") }
        ui.onNodeWithText(context.getString(R.string.dictation_denied)).assertIsDisplayed()
        ui.onNodeWithTag("dictationOpenSettings").assertIsDisplayed()
        ui.onNodeWithTag("chatMessageInput").performTextInput("Typing still works")
        ui.onNodeWithTag("chatMessageInput").assertTextContains("Typing still works")
    }

    @Test fun aFailureExplainsItselfAndKeepsWhatWasHeard() {
        val speech = ScriptedDictation()
        val model = showChat(speech)
        ui.runOnIdle { model.start("chat_null", "", "en-CA") }
        ui.runOnIdle { speech.listener!!.onPartial("Half a sentence") }
        ui.waitForIdle()
        ui.runOnIdle { speech.listener!!.onFailed(DictationFailure.OTHER) }
        ui.onNodeWithText(context.getString(R.string.dictation_failed)).assertIsDisplayed()
        ui.onNodeWithTag("chatMessageInput").assertTextContains("Half a sentence")
    }

    private fun openPrivateAppWith(speech: SpeechDictation): DictationViewModel {
        val dir = Files.createTempDirectory(context.cacheDir.toPath(), "dictation-").toFile()
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val keys = KeyManager(context, File(dir, KeyManager.GATE_FILE_NAME), WrapKeyProvider { key })
        keys.setUp(TEST_PIN)
        val gate = PasscodeGate(keys)
        val auth = AuthViewModel(AuthManager(UnavailableAuthRepository))
        val model = DictationViewModel(speech)
        ui.setContent {
            WeeklyDealsTheme {
                CompositionLocalProvider(LocalDictation provides model) {
                    WeeklyDealsApp(authViewModel = auth, passcodeGate = gate, onUnlock = {})
                }
            }
        }
        ui.onNodeWithTag("grocerySearch").performTextReplacement("#$TEST_PIN")
        ui.onNodeWithTag("submitSearch").performClick()
        ui.waitUntil(60_000) { ui.onAllNodesWithTag("quickExitButton").fetchSemanticsNodes().isNotEmpty() }
        ui.waitForIdle()
        return model
    }

    @Test fun quickExitStopsTheMicrophone() {
        val speech = ScriptedDictation()
        val model = openPrivateAppWith(speech)
        ui.runOnIdle { model.start("anyField", "", "en-CA") }
        ui.runOnIdle { assertTrue(speech.running) }
        ui.onNodeWithTag("quickExitButton").performClick()
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        ui.runOnIdle {
            assertFalse("The microphone must stop on Exit", speech.running)
            assertFalse(model.state.value.listening)
        }
    }

    @Test fun leavingTheAppStopsTheMicrophoneWithoutWaitingToComeBack() {
        val speech = ScriptedDictation()
        val model = openPrivateAppWith(speech)
        ui.runOnIdle { model.start("anyField", "", "en-CA") }
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        // Read before returning: Compose is paused here, so only the lifecycle callback can act.
        assertFalse("The microphone must stop as soon as the app is in the background", speech.running)
    }

    /** Canadian phones are the real audience, and this device may only have the en-US speech pack. */
    @Test fun realRecognizerAcceptsACanadianPhoneLanguage() {
        val real = AndroidSpeechDictation(context)
        assumeTrue("No on-device recognizer on this device", real.isAvailable())
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        val failed = CountDownLatch(1)
        var outcome: DictationFailure? = null
        instrumentation.runOnMainSync {
            real.start("en-CA", object : DictationListener {
                override fun onPartial(text: String) = Unit
                override fun onFinal(text: String) = Unit
                override fun onFailed(failure: DictationFailure) {
                    outcome = failure
                    failed.countDown()
                }
            })
        }
        failed.await(5, TimeUnit.SECONDS)
        instrumentation.runOnMainSync { real.cancel() }
        assertNotEquals(DictationFailure.LANGUAGE_UNAVAILABLE, outcome)
    }

    private companion object {
        const val TEST_PIN = "482913"
    }
}
