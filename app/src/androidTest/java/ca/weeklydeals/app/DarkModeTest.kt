package ca.weeklydeals.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.ImageBitmap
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
import ca.weeklydeals.app.ui.theme.DealsLightColors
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

    /** The colour covering most of the screen, so text and cards do not affect the result. */
    private fun pageColour(): Int = ui.onRoot().captureToImage().dominantColour()

    private fun ImageBitmap.dominantColour(): Int {
        val pixels = IntArray(width * height)
        readPixels(pixels)
        return pixels.toList().groupingBy { it }.eachCount().maxBy { it.value }.key
    }

    @Test fun darkChoiceDarkensThePrivateAppAndNeverTheCover() {
        runBlocking { settings.setTheme(HiddenAppTheme.DARK) }
        launchApp()
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        assertEquals("The cover keeps its grocery palette", cover, pageColour())

        openPrivateSpace()
        assertEquals("The private app must go dark", dark, pageColour())

        ui.onNodeWithTag("quickExitButton").performClick()
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        ui.waitForIdle()
        assertEquals("Exit must bring the grocery cover back", cover, pageColour())
    }

    @Test fun settingsSwitchTheChoiceLiveAndKeepItForNextTime() {
        runBlocking { settings.setTheme(HiddenAppTheme.LIGHT) }
        launchApp()
        openPrivateSpace()
        assertEquals(light, pageColour())

        ui.onNodeWithTag("dashboardTabSettings").performClick()
        ui.onNodeWithTag("settingsTheme").performScrollTo().performClick()
        ui.onNodeWithTag("themeDARK").performClick()
        ui.waitUntil(10_000) { pageColour() == dark }

        ui.onNodeWithTag("themeLIGHT").performClick()
        ui.waitUntil(10_000) { pageColour() == light }

        ui.onNodeWithTag("themeDARK").performClick()
        ui.waitUntil(10_000) { pageColour() == dark }
        val reopened = store()
        runBlocking { reopened.load() }
        assertEquals(HiddenAppTheme.DARK, reopened.state.value.theme)
    }

    private companion object {
        const val TEST_PIN = "482913"
    }
}
