package ca.weeklydeals.app

import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.local.ChainVerification
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.logitnow.LogItNowRoute
import ca.weeklydeals.app.ui.logitnow.LogItNowViewModel
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** #125 on a device: home -> Log it now -> one line saved into the encrypted journal. */
@RunWith(AndroidJUnit4::class)
class LogItNowScreenTest {
    @get:Rule val ui = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val filename = "log-it-now-test-${UUID.randomUUID()}.db"
    private val key = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
    private lateinit var db: DealsDatabase
    private lateinit var repository: NoteRepository
    private val store = ViewModelStore()
    private var exits = 0
    private val photoRequests = mutableListOf<String>()

    @Before fun setUp() {
        System.loadLibrary("sqlcipher")
        db = Room.databaseBuilder(context, DealsDatabase::class.java, filename)
            .openHelperFactory(SupportOpenHelperFactory(key)).build()
        repository = NoteRepository(db.noteDao)
    }

    @After fun tearDown() {
        ui.runOnIdle { store.clear() }
        db.close()
        key.fill(0)
        context.deleteDatabase(filename)
    }

    private fun showDashboard() {
        lateinit var viewModel: LogItNowViewModel
        ui.runOnIdle {
            viewModel = LogItNowViewModel(
                LogItNowViewModel.saverFor(repository),
                voiceSaver = { name, bytes -> bytes.fill(0); name },
                photoAttacher = LogItNowViewModel.photoAttacherFor(repository),
            )
            store.put("logItNow", viewModel)
        }
        ui.setContent {
            WeeklyDealsTheme {
                DashboardScreen(
                    onQuickExit = { exits++ },
                    logItNowContent = { exit, modifier ->
                        LogItNowRoute(viewModel, exit, modifier, onTakePhoto = { photoRequests += it })
                    },
                )
            }
        }
    }

    @Test
    fun oneLineIsSavedFromHomeWellUnderThirtySeconds() {
        showDashboard()
        val started = SystemClock.elapsedRealtime()

        ui.onNodeWithText(context.getString(R.string.log_now_tile)).performClick()
        ui.onNodeWithTag("logNowText").performTextInput("Shouting at the door again")
        ui.onNodeWithTag("logNowSave").performScrollTo().performClick()
        ui.waitUntil(10_000) { runCatching { ui.onNodeWithTag("logNowSaved").assertExists() }.isSuccess }

        val elapsedMs = SystemClock.elapsedRealtime() - started
        ui.onNodeWithTag("logNowSaved").performScrollTo().assertIsDisplayed()
        assertTrue("took $elapsedMs ms", elapsedMs < 30_000)
        val entries = runBlocking { repository.observeAll().first() }
        assertEquals("Shouting at the door again", entries.single().body)
        assertEquals(NoteType.NOTE, entries.single().type)
    }

    @Test
    fun orderBreachChipSavesASecurityEventAndTheChainStillVerifies() {
        showDashboard()
        ui.onNodeWithText(context.getString(R.string.log_now_tile)).performClick()

        ui.onNodeWithTag("logNowChip_ORDER_BREACH").performClick()
        ui.onNodeWithTag("logNowText").performTextInput("Car parked across the street")
        ui.onNodeWithTag("logNowPrompt_BREACH_CONDITION").performScrollTo().performTextInput("Stay 100 m away")
        ui.onNodeWithTag("logNowSave").performScrollTo().performClick()
        ui.waitUntil(10_000) { runCatching { ui.onNodeWithTag("logNowSaved").assertExists() }.isSuccess }

        val entry = runBlocking { repository.observeAll().first() }.single()
        assertEquals(NoteType.SECURITY_EVENT, entry.type)
        assertTrue(entry.body.endsWith(context.getString(R.string.log_now_breach_condition) + " Stay 100 m away"))
        assertTrue(runBlocking { repository.verifyChain() } is ChainVerification.Intact)
    }

    @Test
    fun photoIsOfferedOnlyAfterSavingAndTargetsTheSavedEntry() {
        showDashboard()
        ui.onNodeWithText(context.getString(R.string.log_now_tile)).performClick()
        ui.onNodeWithTag("logNowTakePhoto").assertDoesNotExist()

        ui.onNodeWithTag("logNowText").performTextInput("Bruise on my arm")
        ui.onNodeWithTag("logNowSave").performScrollTo().performClick()
        ui.waitUntil(10_000) { runCatching { ui.onNodeWithTag("logNowTakePhoto").assertExists() }.isSuccess }
        ui.onNodeWithTag("logNowTakePhoto").performScrollTo().performClick()

        val saved = runBlocking { repository.observeAll().first() }.single()
        ui.runOnIdle { assertEquals(listOf(saved.id), photoRequests) }
    }

    @Test
    fun recordingNoticeComesFirstAndTypeInsteadRecordsNothing() {
        showDashboard()
        ui.onNodeWithText(context.getString(R.string.log_now_tile)).performClick()

        ui.onNodeWithTag("logNowRecord").performScrollTo().performClick()
        ui.onNodeWithText(context.getString(R.string.log_now_record_notice_title)).assertIsDisplayed()
        ui.onNodeWithTag("logNowTypeInstead").performClick()

        ui.onNodeWithText(context.getString(R.string.log_now_record_notice_title)).assertDoesNotExist()
        ui.onNodeWithTag("logNowStopRecording").assertDoesNotExist()
        ui.onNodeWithTag("logNowRecord").assertExists()
    }

    @Test
    fun leaveRunsQuickExit() {
        showDashboard()
        ui.onNodeWithText(context.getString(R.string.log_now_tile)).performClick()

        ui.onNodeWithTag("logNowLeave").performScrollTo().performClick()

        ui.runOnIdle { assertEquals(1, exits) }
    }
}
