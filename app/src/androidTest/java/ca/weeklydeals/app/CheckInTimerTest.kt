package ca.weeklydeals.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.checkin.*
import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.ui.checkin.CheckInRoute
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.io.File
import java.util.UUID
import javax.crypto.KeyGenerator
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Isolated AES-encrypted fixture and fake SOS sink. Never sends alerts to real accounts. */
@RunWith(AndroidJUnit4::class)
class CheckInTimerTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = File(context.noBackupFilesDir, "check-in-test-${UUID.randomUUID()}.bin")
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val storage = EncryptedCheckInStore(file, WrapKeyProvider { key })
    private val scheduler = AndroidCheckInScheduler(context)
    private var now = System.currentTimeMillis()
    private val fix = LocationReading(53.5, -113.5, 20.0, now - 30_000)
    private val queued = mutableListOf<Pair<String, LocationReading?>>()
    private val id = UUID.randomUUID().toString()
    private lateinit var coordinator: CheckInCoordinator
    private fun controller() = CheckInCoordinator(storage, scheduler, CheckInNotifier(context), { "fictional-survivor" }, { fix },
        { timer, location, _ -> queued += timer to location; true }, { now }, { id })
    @Before fun prepare() {
        // A freshly installed debug app has neither exact-alarm access nor (Android 13+) permission
        // to post notifications, and the reminder needs both, so grant them here.
        val shell = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun run(command: String) = ParcelFileDescriptor.AutoCloseInputStream(shell.executeShellCommand(command)).use { it.readBytes() }
        run("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
        run("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        val deadline = System.currentTimeMillis() + 5_000
        while (!scheduler.canSchedule() && System.currentTimeMillis() < deadline) Thread.sleep(100)
        assertTrue("Grant exact alarm access on the isolated test device", scheduler.canSchedule())
        coordinator = controller()
    }

    @After fun clear() {
        // Skipped when prepare() failed, so its message isn't hidden behind a lateinit error.
        if (::coordinator.isInitialized) runBlocking { coordinator.clear() }
        scheduler.cancel(id); file.delete(); CheckInNotifier(context).hide()
    }

    @Test fun onTimeCheckInCancelsTheNativeAlarmAndSendsNothing() {
        ui.setContent { WeeklyDealsTheme { CheckInRoute(coordinator, {}) } }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("checkInStart").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        ui.onNodeWithTag("checkInPreset2").performScrollTo().performClick()
        ui.onNodeWithTag("checkInNote").performScrollTo().performTextInput("Fictional private appointment")
        ui.onNodeWithTag("checkInStart").performScrollTo().performClick()
        ui.waitUntil(15_000) { coordinator.state.value?.phase == CheckInPhase.ACTIVE }
        val plan = coordinator.state.value!!
        assertEquals(plan.remindAt, context.getSystemService(AlarmManager::class.java).nextAlarmClock.triggerTime)
        assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains("Fictional private appointment"))
        saveScreen("active-timer")
        ui.onNodeWithTag("checkInNow").performScrollTo().performClick()
        ui.waitUntil(10_000) { coordinator.state.value?.phase == CheckInPhase.CHECKED_IN }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("checkInBusy").fetchSemanticsNodes().isEmpty() }
        now += 120_000
        runBlocking { coordinator.tick(id) }
        assertTrue(queued.isEmpty())
        assertNull(context.getSystemService(AlarmManager::class.java).nextAlarmClock)
    }

    @Test fun missingAfterLeavingTheScreenQueuesTheOriginalLocationOnce() {
        var visible by mutableStateOf(true)
        ui.setContent { WeeklyDealsTheme { if (visible) CheckInRoute(coordinator, {}) } }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("checkInStart").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        ui.onNodeWithTag("checkInPreset2").performScrollTo().performClick()
        ui.onNodeWithTag("checkInStart").performScrollTo().performClick()
        ui.waitUntil(15_000) { coordinator.state.value?.phase == CheckInPhase.ACTIVE }
        ui.runOnIdle { visible = false }
        ui.waitForIdle()
        now += 120_000
        val reopened = controller()
        runBlocking { assertTrue(reopened.recover()); assertTrue(reopened.tick(id)) }
        assertEquals(listOf(id to fix), queued)
        assertEquals(CheckInPhase.SOS_QUEUED, storage.read()!!.phase)
    }

    @Test fun reminderUsesOnlyCoverWordingAndNoPrivatePayload() {
        runBlocking { coordinator.start(2, "Secret appointment must stay private") }
        now += 60_000
        runBlocking { coordinator.tick(id) }
        val manager = context.getSystemService(NotificationManager::class.java)
        ui.waitUntil(5000) { manager.activeNotifications.any { it.id == CheckInNotifier.ID } }
        val reminder = manager.activeNotifications.single { it.id == CheckInNotifier.ID }.notification
        assertEquals(CheckInNotifier.TITLE, reminder.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(CheckInNotifier.BODY, reminder.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertFalse(reminder.extras.toString().contains("Secret appointment"))
        assertNotNull(reminder.contentIntent)
        assertTrue(reminder.actions.isNullOrEmpty())
        assertTrue(queued.isEmpty())
        now += 60_000
        runBlocking { coordinator.tick(id) }
        assertEquals(listOf(id to fix), queued)
        assertTrue(manager.activeNotifications.none { it.id == CheckInNotifier.ID })
    }

    @Test fun dashboardTileOpensTheRealTimerScreen() {
        ui.setContent { WeeklyDealsTheme { DashboardScreen(onQuickExit = {}, checkInContent = { location, modifier ->
            CheckInRoute(coordinator, location, modifier, showTitle = false)
        }) } }
        ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText("Check-in timer"))
        ui.onNodeWithText("Check-in timer").performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("checkInStart").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        ui.onAllNodesWithText("Check-in timer").assertCountEquals(1)
        ui.onNodeWithText("Set a time to check in.").assertIsDisplayed()
        saveScreen("dashboard-check-in")
    }

    private fun saveScreen(name: String) {
        val destination = File(context.getExternalFilesDir(null), "check-in-test").apply { mkdirs() }
        File(destination, "$name.png").outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
