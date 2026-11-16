package ca.weeklydeals.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.export.EvidenceExports
import ca.weeklydeals.app.data.export.SharedEvidencePdf
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.NotePhotoEntity
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.ui.export.EvidenceExportRoute
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Only synthetic entries in a separate encrypted test database; no real account or PIN. */
@RunWith(AndroidJUnit4::class)
class EvidenceExportTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val filename = "evidence-test-${UUID.randomUUID()}.db"
    private val key = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
    private lateinit var db: DealsDatabase
    private lateinit var repository: NoteRepository
    private var time = System.currentTimeMillis() - 60_000L

    @Before fun setUp() {
        System.loadLibrary("sqlcipher")
        db = Room.databaseBuilder(context, DealsDatabase::class.java, filename).openHelperFactory(SupportOpenHelperFactory(key)).build()
        repository = NoteRepository(db.noteDao) { time }
    }
    @After fun tearDown() {
        EvidenceExports.clearAll()
        db.close()
        key.fill(0)
        context.deleteDatabase(filename)
    }

    @Test fun wrongPinIsBlockedAndCorrectPinSharesSeekablePdfWithPhotos() {
        val now = time + 1000L
        runBlocking {
            val note = repository.create(title = "Fictional evidence note", body = (1..120).joinToString("\n") { "Fictional detail $it. This is synthetic test information." })
            val bitmap = Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            val output = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)
            bitmap.recycle()
            db.noteDao.insertPhotos(listOf(NotePhotoEntity("test-photo", note.id, "image/jpeg", output.toByteArray(), now)))
            time += 2000L
            val edited = checkNotNull(repository.edit(note.id, note.title, note.body))
            val destination = File(context.getExternalFilesDir(null), "evidence-export-test").apply { mkdirs() }
            File(destination, "expected-times.json").writeText("{\"createdAt\":${note.createdAt},\"updatedAt\":${edited.updatedAt},\"attachedAt\":$now}")
            repository.create(NoteType.SECURITY_EVENT, "Fictional security event", "Synthetic event details.")
        }
        val exported = AtomicReference<SharedEvidencePdf?>()
        val verify: suspend (String) -> Boolean = { it == "648291" }
        ui.setContent { WeeklyDealsTheme { EvidenceExportRoute(repository, verify, onShare = { exported.set(it) }) } }
        saveScreen("export-screen")
        ui.onNodeWithTag("evidenceNotes").performScrollTo().performClick()
        ui.onNodeWithTag("evidenceEvents").performScrollTo().performClick()
        ui.onNodeWithTag("evidenceExport").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithTag("evidenceNotes").performScrollTo().performClick()
        ui.onNodeWithTag("evidenceEvents").performScrollTo().performClick()
        submit("111111")
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("evidenceError").fetchSemanticsNodes().isNotEmpty() }
        assertNull(exported.get())
        saveScreen("wrong-pin")
        submit("648291")
        ui.waitUntil(30_000) { exported.get() != null }
        val pdf = exported.get()!!
        assertEquals(2, pdf.entries)
        assertEquals(1, pdf.photos)
        val destination = File(context.getExternalFilesDir(null), "evidence-export-test").apply { mkdirs() }
        // A real seekable provider descriptor, as required by Android PDF viewers.
        context.contentResolver.openFileDescriptor(pdf.uri, "r")!!.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                assertTrue(renderer.pageCount > 1)
                var hasPhoto = false
                for (index in 0 until renderer.pageCount) renderer.openPage(index).use { page ->
                    val image = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val pixels = IntArray(image.width * image.height)
                    image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
                    if (pixels.count { Color.red(it) > 180 && Color.green(it) < 80 && Color.blue(it) < 80 } > 500) hasPhoto = true
                    File(destination, "page-${index + 1}.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    image.recycle()
                }
                assertTrue("The attached red test photo is present", hasPhoto)
            }
        }
        context.contentResolver.openInputStream(pdf.uri)!!.use { input ->
            File(destination, "synthetic-evidence.pdf").outputStream().use { input.copyTo(it) }
        }
        // Untrusted shell UID has no grant, even though it knows the URI.
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            val pipes = instrumentation.uiAutomation.executeShellCommandRwe("content read --uri ${pdf.uri}")
            pipes[1].close()
            val stdout = android.os.ParcelFileDescriptor.AutoCloseInputStream(pipes[0]).bufferedReader().use { it.readText() }
            val stderr = android.os.ParcelFileDescriptor.AutoCloseInputStream(pipes[2]).bufferedReader().use { it.readText() }
            val response = stdout + stderr
            assertTrue("Ungranted access must be denied: ${response.take(300)}", response.contains("Permission Denial") || response.contains("SecurityException"))
        }
        EvidenceExports.discard(pdf.uri)
        assertThrows(java.io.FileNotFoundException::class.java) { context.contentResolver.openFileDescriptor(pdf.uri, "r") }
    }

    @Test fun leavingDuringPinVerificationDoesNotOpenSharing() {
        val release = CompletableDeferred<Boolean>()
        val exported = AtomicReference<SharedEvidencePdf?>()
        var visible by mutableStateOf(true)
        val verify: suspend (String) -> Boolean = { release.await() }
        ui.setContent { WeeklyDealsTheme { if (visible) EvidenceExportRoute(repository, verify, onShare = { exported.set(it) }) } }
        submit("648291")
        ui.onNodeWithTag("evidenceBusy").performScrollTo().assertExists()
        ui.runOnIdle { visible = false }
        ui.waitForIdle()
        release.complete(true)
        ui.waitForIdle()
        assertNull(exported.get())
    }

    @Test fun emptySelectionShowsMessageAndDoesNotShare() {
        val exported = AtomicReference<SharedEvidencePdf?>()
        val verify: suspend (String) -> Boolean = { true }
        ui.setContent { WeeklyDealsTheme { EvidenceExportRoute(repository, verify, onShare = { exported.set(it) }) } }
        submit("648291")
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("evidenceError").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("No entries match these dates and types. Try a different selection.").performScrollTo().assertIsDisplayed()
        assertNull(exported.get())
    }

    @Test fun backgroundingDuringVerificationCancelsTheExport() {
        val release = CompletableDeferred<Boolean>()
        val exported = AtomicReference<SharedEvidencePdf?>()
        val verify: suspend (String) -> Boolean = { release.await() }
        ui.setContent { WeeklyDealsTheme { EvidenceExportRoute(repository, verify, onShare = { exported.set(it) }) } }
        submit("648291")
        ui.onNodeWithTag("evidenceBusy").performScrollTo().assertExists()
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        release.complete(true)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        ui.waitForIdle()
        assertNull(exported.get())
        ui.onNodeWithTag("evidenceBusy").assertDoesNotExist()
    }

    @Test fun approvedExportOpensTheActualAndroidShareSheet() {
        runBlocking { repository.create(title = "Fictional share demo", body = "Synthetic information only.") }
        val verify: suspend (String) -> Boolean = { true }
        ui.setContent { WeeklyDealsTheme { EvidenceExportRoute(repository, verify) } }
        submit("648291")
        var opened = false
        try {
            val deadline = android.os.SystemClock.elapsedRealtime() + 20_000L
            while (android.os.SystemClock.elapsedRealtime() < deadline) {
                val descriptor = instrumentation.uiAutomation.executeShellCommand("dumpsys activity activities")
                val activities = android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
                if (activities.lineSequence().any { (it.contains("topResumedActivity=") || it.contains("mResumedActivity:")) && it.contains("ChooserActivity") }) {
                    opened = true; break
                }
                Thread.sleep(100)
            }
            assertTrue("Android's resolver/share sheet opened", opened)
            val screenshot = instrumentation.uiAutomation.takeScreenshot()
            if (screenshot != null) {
                val destination = File(context.getExternalFilesDir(null), "evidence-export-test").apply { mkdirs() }
                File(destination, "android-share-sheet.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                screenshot.recycle()
            }
        } finally { if (opened) instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK) }
    }

    private fun submit(pin: String) {
        ui.onNodeWithTag("evidenceExport").performScrollTo().performClick()
        ui.onNodeWithTag("evidencePin").performTextInput(pin)
        ui.onNodeWithTag("evidenceConfirm").assertIsEnabled().performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("evidencePin").fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty() }
    }

    private fun saveScreen(name: String) {
        val destination = File(context.getExternalFilesDir(null), "evidence-export-test").apply { mkdirs() }
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        File(destination, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
