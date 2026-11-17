package ca.weeklydeals.app

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelStore
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import ca.weeklydeals.app.ui.auth.AuthViewModel
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNoException
import org.junit.Assume.assumeNotNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs WeeklyDealsApp in an isolated ComponentActivity with fake auth, an in-memory wrap key,
 * and unique fixture files. It never signs out a real account or opens/erases the app database.
 * Uses the OS screenshot path without clearing FLAG_SECURE. Physical screen mirroring/casting
 * still needs a hardware check, because an emulator cannot prove a particular casting receiver.
 */
@RunWith(AndroidJUnit4::class)
class ScreenPrivacyTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val models = ViewModelStore()
    private lateinit var fixtureDir: File
    private lateinit var recordingDir: File
    @Volatile private var openStore: () -> Unit = {}
    @Volatile private var closeStore: () -> Unit = {}

    @Before fun prepareIsolatedFictionalApp() {
        fixtureDir = Files.createTempDirectory(context.cacheDir.toPath(), "screen-privacy-").toFile()
        recordingDir = Files.createTempDirectory(
            (context.externalCacheDir ?: context.cacheDir).toPath(), "screen-privacy-video-",
        ).toFile()
        val wrapKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val keyManager = KeyManager(context, File(fixtureDir, KeyManager.GATE_FILE_NAME), WrapKeyProvider { wrapKey })
        keyManager.setUp(TEST_PIN)
        val gate = PasscodeGate(keyManager)
        val auth = AuthViewModel(AuthManager(UnavailableAuthRepository))
        models.put("isolated-privacy-auth", auth)
        ui.setContent {
            WeeklyDealsTheme {
                WeeklyDealsApp(
                    authViewModel = auth,
                    passcodeGate = gate,
                    onUnlock = { openStore() },
                    onLock = { closeStore() },
                    onPrivacyChanged = { secure ->
                        if (secure) ui.activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        else ui.activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    },
                )
            }
        }
    }

    @After fun removeOnlyTestFixtures() {
        ui.runOnIdle { models.clear() }
        if (::fixtureDir.isInitialized) {
            check(fixtureDir.canonicalFile.parentFile == context.cacheDir.canonicalFile)
            check(fixtureDir.name.startsWith("screen-privacy-"))
            fixtureDir.deleteRecursively()
        }
        if (::recordingDir.isInitialized) {
            check(recordingDir.canonicalFile.parentFile == (context.externalCacheDir ?: context.cacheDir).canonicalFile)
            check(recordingDir.name.startsWith("screen-privacy-video-"))
            recordingDir.deleteRecursively()
        }
    }

    @Test fun repeatedSearchWhilePinUnlockIsOpeningDoesNotDiscardTheUnlock() {
        val opening = CountDownLatch(1)
        val finishOpening = CountDownLatch(1)
        val opens = AtomicInteger()
        openStore = {
            opens.incrementAndGet()
            opening.countDown()
            check(finishOpening.await(30, TimeUnit.SECONDS)) { "Test did not release its fictional store" }
        }
        try {
            ui.onNodeWithTag("grocerySearch").performTextReplacement("#$TEST_PIN")
            ui.onNodeWithTag("submitSearch").performClick()
            assertTrue("The fictional store should start opening", opening.await(30, TimeUnit.SECONDS))
            // The PIN is deliberately cleared from the cover immediately. A second tap submits
            // an empty field; it must not invalidate the correct unlock already in progress.
            ui.onNodeWithTag("submitSearch").performClick()
            finishOpening.countDown()
            ui.waitUntil(15_000) { ui.onAllNodesWithTag("quickExitButton").fetchSemanticsNodes().isNotEmpty() }
            ui.waitForIdle()
            assertEquals(1, opens.get())
            assertSecureFlag(expected = true)
        } finally {
            finishOpening.countDown()
        }
    }

    @Test fun editingSearchWhilePinUnlockIsOpeningKeepsTheCoverAndClosesTheStore() {
        val opening = CountDownLatch(1)
        val finishOpening = CountDownLatch(1)
        val closed = CountDownLatch(1)
        openStore = {
            opening.countDown()
            check(finishOpening.await(30, TimeUnit.SECONDS)) { "Test did not release its fictional store" }
        }
        closeStore = { closed.countDown() }
        try {
            ui.onNodeWithTag("grocerySearch").performTextReplacement("#$TEST_PIN")
            ui.onNodeWithTag("submitSearch").performClick()
            assertTrue("The fictional store should start opening", opening.await(30, TimeUnit.SECONDS))
            ui.onNodeWithTag("grocerySearch").performTextReplacement("milk")
            finishOpening.countDown()
            assertTrue("Editing the search must close the stale opening", closed.await(15, TimeUnit.SECONDS))
            ui.waitForIdle()
            ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
            assertTrue(ui.onAllNodesWithTag("quickExitButton").fetchSemanticsNodes().isEmpty())
            assertSecureFlag(expected = false)
        } finally {
            finishOpening.countDown()
        }
    }

    @Test fun nativeScreenshotShowsCoverAndRedactsPrivateScreenUntilQuickExit() {
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        assertSecureFlag(expected = false)
        val cover = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        assertNotNull("The OS must allow capturing the public cover.", cover)
        cover!!.useBitmap { assertFalse("The public cover should be visible in an OS screenshot.", isCentreRedacted(it)) }

        openPrivateSpace()
        assertSecureFlag(expected = true)
        // FLAG_SECURE updates the window asynchronously. Wait for the native compositor result,
        // rather than treating a Compose capture as evidence of OS screenshot protection.
        ui.waitUntil(10_000) {
            val hidden = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            hidden == null || hidden.useBitmap(::isCentreRedacted)
        }

        ui.onNodeWithTag("quickExitButton").performClick()
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        assertSecureFlag(expected = false)
        ui.waitUntil(10_000) {
            val afterExit = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            afterExit != null && afterExit.useBitmap { !isCentreRedacted(it) }
        }
    }

    @Test fun nativeScreenRecordingRedactsThePrivateAppSurface() {
        assertSecureFlag(expected = false)
        assertRecordedSurface(expectedRedacted = false, name = "cover")
        openPrivateSpace()
        assertSecureFlag(expected = true)
        assertRecordedSurface(expectedRedacted = true, name = "private")
        ui.onNodeWithTag("quickExitButton").performClick()
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        assertSecureFlag(expected = false)
        assertRecordedSurface(expectedRedacted = false, name = "after-exit")
    }

    private fun assertRecordedSurface(expectedRedacted: Boolean, name: String) {
        val recording = File(recordingDir, "$name-screenrecord.mp4")
        val shellPath = "/data/local/tmp/${recordingDir.name}-$name.mp4"
        check(shellPath.matches(Regex("[A-Za-z0-9_./-]+")))
        try {
            val path = recording.absolutePath
            // UiAutomation tokenizes arguments directly; it does not interpret shell quotes.
            val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("screenrecord --time-limit 2 $shellPath")
            val output = ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
            // The recorder runs as shell. Copy through its stdout into an app-owned file so the
            // decoder never relies on reading a shell-owned file across Android's storage boundary.
            val video = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cat $shellPath")
            ParcelFileDescriptor.AutoCloseInputStream(video).use { input ->
                recording.outputStream().use { destination -> input.copyTo(destination) }
            }
            assumeTrue("This emulator could not encode an OS screen recording: $output",
                recording.isFile && recording.length() > 0L)
            val retriever = MediaMetadataRetriever()
            try {
                val frame = try {
                    retriever.setDataSource(path)
                    retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST)
                } catch (unsupported: RuntimeException) {
                    assumeNoException("This emulator could not decode the OS recording.", unsupported)
                    return
                }
                assumeNotNull("The emulator encoder produced no decodable video frame.", frame)
                frame!!.useBitmap {
                    if (expectedRedacted) {
                        assertTrue("The native video must redact the secure app surface, not only create a file.",
                            isCentreRedacted(it))
                    } else {
                        assertFalse("The native video must show the public cover ($name).",
                            isCentreRedacted(it))
                    }
                }
            } finally {
                retriever.release()
            }
        } finally {
            val cleanup = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("rm -f $shellPath")
            ParcelFileDescriptor.AutoCloseInputStream(cleanup).use { it.readBytes() }
            recording.delete()
        }
    }

    @Test fun sandboxWalletAndLocalHelpAreInteractiveInsideTheSecureSpace() {
        openPrivateSpace()
        openTile(R.string.hidden_root_emergency_wallet_912584)
        assertSecureFlag(expected = true)
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("walletAmount").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("walletAmount").performScrollTo().performTextReplacement("12.50")
        ui.onNodeWithTag("walletAddTestFunds").performScrollTo().performClick()
        ui.waitUntil(10_000) {
            ui.onAllNodesWithText(context.getString(R.string.wallet_add_success)).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithTag("walletBack").performScrollTo().performClick()
        openTile(R.string.hidden_root_app_help_6029e8)
        assertSecureFlag(expected = true)
        ui.onNodeWithTag("helpPrompt_PAIRING").performScrollTo().performClick()
        ui.waitUntil(10_000) {
            ui.onAllNodesWithText(context.getString(R.string.help_chat_reply_pairing)).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithTag("quickExitButton").performClick()
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        assertSecureFlag(expected = false)
    }

    /** The tiles are in a lazy grid, so a tile further down only exists once it's scrolled to. */
    private fun openTile(label: Int) {
        val text = context.getString(label)
        val section = when (label) {
            R.string.hidden_root_documents_687c82, R.string.hidden_root_notes_incidents_8d00c0, R.string.preparation_medical_title -> "dashboardTabRecords"
            R.string.hidden_root_trusted_contacts_515bbf, R.string.hidden_root_messages_f1702b, R.string.hidden_root_your_information_dda1e0, R.string.hidden_root_support_f32d5a -> "dashboardTabPeople"
            else -> "dashboardTabHome"
        }
        ui.onNodeWithTag(section).performClick()
        ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText(text))
        ui.onNodeWithText(text).performClick()
    }

    private fun openPrivateSpace() {
        ui.onNodeWithTag("grocerySearch").performTextReplacement("#$TEST_PIN")
        ui.onNodeWithTag("submitSearch").performClick()
        ui.waitUntil(60_000) { ui.onAllNodesWithTag("quickExitButton").fetchSemanticsNodes().isNotEmpty() }
        ui.waitForIdle()
    }

    private fun assertSecureFlag(expected: Boolean) {
        ui.activityRule.scenario.onActivity { activity ->
            val secure = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
            if (expected) assertTrue("Private screen must set FLAG_SECURE.", secure)
            else assertFalse("Public cover must allow capture.", secure)
        }
    }

    /** Ignore system bars; Android blanks the secure app surface in screenshots. */
    private fun isCentreRedacted(bitmap: Bitmap): Boolean {
        var samples = 0
        var black = 0
        for (x in bitmap.width / 5 until bitmap.width * 4 / 5 step 12) {
            for (y in bitmap.height / 4 until bitmap.height * 3 / 4 step 12) {
                val pixel = bitmap.getPixel(x, y)
                samples++
                if (Color.red(pixel) < 12 && Color.green(pixel) < 12 && Color.blue(pixel) < 12) black++
            }
        }
        return samples > 0 && black.toDouble() / samples > 0.95
    }

    private inline fun <T> Bitmap.useBitmap(block: (Bitmap) -> T): T = try { block(this) } finally { recycle() }

    private companion object { const val TEST_PIN = "734182" }
}
