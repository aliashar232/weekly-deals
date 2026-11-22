package ca.weeklydeals.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import ca.weeklydeals.app.data.settings.HiddenAppTheme
import ca.weeklydeals.app.data.settings.PrivateSettingsStore
import ca.weeklydeals.app.ui.auth.AuthViewModel
import ca.weeklydeals.app.ui.theme.DealsDarkColors
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.io.File
import java.nio.file.Files
import javax.crypto.KeyGenerator
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Demo test for 51.3: the real app follows the theme choice and the grocery cover keeps its own palette
 * (design doc 3.3.7). Runs WeeklyDealsApp with fake auth and fixture files, as ScreenPrivacyTest
 * does, but leaves FLAG_SECURE off so the page colour can be read back.
 */
@RunWith(AndroidJUnit4::class)
class DarkModeTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val wrapKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private lateinit var fixtureDir: File
    private lateinit var settings: PrivateSettingsStore

    private val light = ca.weeklydeals.app.ui.theme.PrivateLightColors.background.toArgb()
    private val cover = ca.weeklydeals.app.ui.cover.ShopCanvas.toArgb()
    private val dark = DealsDarkColors.background.toArgb()

    @Before fun prepare() {
        fixtureDir = Files.createTempDirectory(context.cacheDir.toPath(), "dark-mode-").toFile()
        settings = store()
    }

    @After fun removeFixtures() {
        check(fixtureDir.canonicalFile.parentFile == context.cacheDir.canonicalFile)
        check(fixtureDir.name.startsWith("dark-mode-"))
        fixtureDir.deleteRecursively()
    }

    private fun store() = PrivateSettingsStore(File(fixtureDir, PrivateSettingsStore.FILE_NAME), WrapKeyProvider { wrapKey })

    private fun launchApp() {
        val keys = KeyManager(context, File(fixtureDir, KeyManager.GATE_FILE_NAME), WrapKeyProvider { wrapKey })
        keys.setUp(TEST_PIN)
        val gate = PasscodeGate(keys)
        val auth = AuthViewModel(AuthManager(UnavailableAuthRepository))
        ui.setContent {
            WeeklyDealsTheme {
                WeeklyDealsApp(
                    authViewModel = auth,
                    passcodeGate = gate,
                    onUnlock = {},
                    getPrivateSettingsStore = { settings },
                )
            }
        }
    }

    private fun openPrivateSpace() {
        ui.onNodeWithTag("grocerySearch").performTextReplacement("#$TEST_PIN")
        ui.onNodeWithTag("submitSearch").performClick()
        ui.waitUntil(60_000) { ui.onAllNodesWithTag("quickExitButton").fetchSemanticsNodes().isNotEmpty() }
        ui.waitForIdle()
    }

    /** The gutters show the page colour. A card can occupy more space than the page behind it. */
    private fun showsPageColour(expected: Int): Boolean {
        val image = ui.onRoot().captureToImage()
        val stripWidth = minOf(4, image.width)
        val pixels = IntArray(stripWidth * image.height)
        image.readPixels(pixels, width = stripWidth, height = image.height)
        return pixels.count { it == expected } >= pixels.size / 5
    }

    @Test fun darkChoiceDarkensThePrivateAppAndNeverTheCover() {
        runBlocking { settings.setTheme(HiddenAppTheme.DARK) }
        launchApp()
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        org.junit.Assert.assertTrue("The cover keeps its grocery palette", showsPageColour(cover))

        openPrivateSpace()
        org.junit.Assert.assertTrue("The private app must go dark", showsPageColour(dark))

        ui.onNodeWithTag("quickExitButton").performClick()
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        ui.waitForIdle()
        org.junit.Assert.assertTrue("Exit must bring the grocery cover back", showsPageColour(cover))
    }

    @Test fun settingsSwitchTheChoiceLiveAndKeepItForNextTime() {
        runBlocking { settings.setTheme(HiddenAppTheme.LIGHT) }
        launchApp()
        openPrivateSpace()
        org.junit.Assert.assertTrue(showsPageColour(light))

        ui.onNodeWithTag("dashboardTabSettings").performClick()
        ui.onNodeWithTag("settingsTheme").performScrollTo().performClick()
        ui.onNodeWithTag("themeDARK").performClick()
        ui.waitUntil(10_000) { showsPageColour(dark) }

        ui.onNodeWithTag("themeLIGHT").performClick()
        ui.waitUntil(10_000) { showsPageColour(light) }

        ui.onNodeWithTag("themeDARK").performClick()
        ui.waitUntil(10_000) { showsPageColour(dark) }
        val reopened = store()
        runBlocking { reopened.load() }
        assertEquals(HiddenAppTheme.DARK, reopened.state.value.theme)
    }

    private companion object {
        const val TEST_PIN = "482913"
    }
}
