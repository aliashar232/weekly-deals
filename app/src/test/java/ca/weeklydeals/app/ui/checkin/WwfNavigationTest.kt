package ca.weeklydeals.app.ui.checkin

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import ca.weeklydeals.app.data.checkin.FakeIntakeRepository
import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import ca.weeklydeals.app.data.settings.PrivateSettingsStore
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.io.File
import javax.crypto.KeyGenerator
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w412dp-h915dp-xhdpi")
class WwfNavigationTest {
    @get:Rule val ui = createComposeRule()
    @get:Rule val temp = TemporaryFolder()
    private var exited = false

    private fun launchHome() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val prefs = PrivateSettingsStore(File(temp.root,"prefs"), WrapKeyProvider { key })
        val repo = FakeIntakeRepository()
        ui.setContent {
            WeeklyDealsTheme {
                DashboardScreen(onQuickExit = { exited = true }, shortcutSettings = prefs,
                    wwfIntake = repo, wwfUid = "fictional",
                    logItNowContent = { _, _ -> Text("Log screen opened") })
            }
        }
    }

    @Test fun fixedHomeOpensLogging() {
        launchHome()
        listOf("Get help now","Log what happened","My plan","More").forEach { ui.onNodeWithText(it).assertIsDisplayed() }
        ui.onNodeWithText("Log what happened").performClick()
        ui.onNodeWithText("Log screen opened").assertIsDisplayed()
    }

    @Test fun firstPlanShowsConsentAndImmediateCrisisHelp() {
        launchHome()
        ui.onNodeWithText("My plan").performClick()
        ui.onNodeWithText("Start WWF check-in").performClick()
        ui.onNodeWithText("Start").performScrollTo().performClick()
        ui.onNodeWithText("Yes").performClick()
        ui.onNodeWithText("Need help right now?").assertExists()
        ui.onNodeWithText("Pressure on the neck", substring=true).assertExists()
        ui.onNodeWithTag("quickExitButton").performClick()
        assertTrue(exited)
    }

    @Test fun betaCrisisHelpAppearsWhileTypingAndClearRemovesTheDraft() {
        ui.setContent {
            WeeklyDealsTheme {
                ca.weeklydeals.app.ui.help.TalkItThroughScreen(
                    client = { error("No network request expected") }, onUseOfflineGuide = {})
            }
        }
        ui.onNodeWithTag("talkConsentAccept").performClick()
        ui.onNodeWithText("BETA · AI can be wrong").assertIsDisplayed()
        ui.onNodeWithTag("talkInput").performTextInput("he has a gun")
        ui.onNodeWithText("Need help right now?").assertExists()
        ui.onNodeWithText("Clear chat").performClick()
        ui.onNodeWithText("Need help right now?").assertDoesNotExist()
    }

    @Test fun goingDarkSkipAdvancesWithWarning() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val prefs = PrivateSettingsStore(File(temp.root, "guide"), WrapKeyProvider { key })
        ui.setContent { WeeklyDealsTheme {
            ca.weeklydeals.app.ui.dashboard.GoingDarkScreen(prefs)
        } }
        ui.onNodeWithText("This can be noticed:", substring = true).assertExists()
        ui.onNodeWithText("Skip").performClick()
        ui.waitUntil(5000) { prefs.state.value.guideProgress == "S" }
        ui.onNodeWithText("Check what devices and accounts are shared").assertExists()
    }
}
