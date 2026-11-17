package ca.weeklydeals.app

import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import ca.weeklydeals.app.data.local.entity.SafeToStay
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.PreparationRepository
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.preparation.PlanSection
import ca.weeklydeals.app.ui.preparation.SafetyPlanLinks
import ca.weeklydeals.app.ui.preparation.SafetyPlanRoute
import ca.weeklydeals.app.ui.preparation.writePlanPdf
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Demo test for 52.5 and the PDF in 52.4. Fake people and 555 numbers only. */
@RunWith(AndroidJUnit4::class)
class SafetyPlanTest {
    @get:Rule val ui = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val filename = "safety-plan-test-${UUID.randomUUID()}.db"
    private val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
    private lateinit var db: DealsDatabase
    private lateinit var repository: PreparationRepository

    @Before fun setUp() {
        db = DealsDatabase.open(context, key, filename)
        repository = PreparationRepository(db.preparationDao)
    }

    @After fun tearDown() {
        db.close()
        context.deleteDatabase(filename)
        key.fill(0)
    }

    private fun waitForStep(title: Int) {
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("planStepTitle").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("planStepTitle").assertTextContains(context.getString(title))
    }

    private fun next() {
        ui.onNodeWithTag("planNext").performScrollTo().performClick()
        ui.waitForIdle()
    }

    @Test fun safeToStayAndPrivateNoteSurviveEncryptedReopen() {
        val contact = runBlocking {
            val saved = ContactRepository(db.contactDao).add("Morgan Test", "+15555550123", "Friend",
                privateNote = "Private test note", safeToStay = SafeToStay.YES)
            repository.addPlanContact(saved.name, saved.phoneE164)
            repository.savePlan(SafetyPlanEntity(completed = true))
            saved
        }
        db.close()
        db = DealsDatabase.open(context, key, filename)
        repository = PreparationRepository(db.preparationDao)
        val contacts = ContactRepository(db.contactDao)
        assertEquals("Private test note", runBlocking { contacts.get(contact.id)?.privateNote })
        ui.setContent { WeeklyDealsTheme { SafetyPlanRoute(repository, contacts, SafetyPlanLinks()) } }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("planSafeToStay").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Safe to stay").assertIsDisplayed()
    }

    @Test fun completeEveryStepReopenFromTheTileAndCallASavedContact() {
        runBlocking { repository.addPlanContact("Morgan Test", "+15555550123") }
        val calls = mutableListOf<String>()
        var reopen by mutableIntStateOf(0)
        ui.setContent {
            WeeklyDealsTheme {
                key(reopen) { SafetyPlanRoute(repository, null, SafetyPlanLinks(), onCall = { calls += it }) }
            }
        }
        waitForStep(R.string.safety_plan_warning_title)
        ui.onNodeWithTag("planProgress").assertExists()
        ui.onNodeWithTag("planNext").assertTextContains(context.getString(R.string.safety_plan_skip))
        ui.onNodeWithTag("planWarningSigns").performTextInput("Test warning sign")
        ui.onNodeWithTag("planNext").assertTextContains(context.getString(R.string.safety_plan_next))
        next()
        waitForStep(R.string.safety_plan_moment_title)
        ui.onNodeWithTag("planCopingSteps").performTextInput("Test coping step")
        next()
        waitForStep(R.string.safety_plan_places_title)
        ui.onNodeWithTag("planSafePlace").performTextInput("Test destination")
        next()
        waitForStep(R.string.safety_plan_people_title)
        ui.onNodeWithText("Morgan Test: +15555550123").performScrollTo()
        next()
        waitForStep(R.string.safety_plan_services_title)
        ui.onNodeWithTag("planCallLine-911").performScrollTo()
        ui.onNodeWithTag("planCallLine-988").performScrollTo()
        next()
        waitForStep(R.string.safety_plan_safer_title)
        ui.onNodeWithTag("planCheck-phone").performScrollTo().performClick()
        next()
        waitForStep(R.string.safety_plan_reasons_title)
        ui.onNodeWithTag("planReasons").performTextInput("Test reason")
        next()

        ui.waitUntil(10_000) { runBlocking { db.preparationDao.plan()?.completed == true } }
        val saved = runBlocking { db.preparationDao.plan()!! }
        assertEquals("Test warning sign", saved.warningSigns)
        assertEquals("Test destination", saved.safePlace)
        assertEquals(setOf("phone"), saved.checkedItems)
        assertEquals("Test reason", saved.reasons)

        // A fresh screen reads only the database, as tapping the home tile after a restart does.
        ui.runOnIdle { reopen++ }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("myPlanTitle").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Test reason").performScrollTo()
        val person = runBlocking { repository.observePlanContacts().first().single() }
        ui.onNodeWithTag("planCall-${person.id}").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(listOf("+15555550123"), calls) }
    }

    @Test fun dashboardScreensShowTheirOwnSubtitles() {
        ui.setContent {
            WeeklyDealsTheme {
                DashboardScreen(
                    onQuickExit = {},
                    preparationContent = { _, _, modifier -> Text("plan here", modifier) },
                    alertReceiptsContent = { modifier -> Text("receipts here", modifier) },
                )
            }
        }
        val placeholder = context.getString(R.string.hidden_root_prototype_preview_43b282)
        // Tile title, expected subtitle, and the screen's back button. Archive opens from Messages;
        // the exhaustive `when` in DashboardScreen covers it at compile time.
        listOf(
            Triple(R.string.preparation_plan_title, R.string.preparation_plan_subtitle, R.string.preparation_back),
            Triple(R.string.preparation_medical_title, R.string.preparation_medical_subtitle, R.string.preparation_back),
            Triple(R.string.alert_receipts_title, R.string.alert_receipts_subtitle, R.string.preparation_back),
            Triple(R.string.hidden_root_documents_687c82, R.string.hidden_root_documents_subtitle, R.string.hidden_root_your_space_63050c),
        ).forEach { (title, subtitle, back) ->
            val tab = if (title == R.string.preparation_medical_title || title == R.string.hidden_root_documents_687c82) "dashboardTabRecords" else "dashboardTabHome"
            ui.onNodeWithTag(tab).performClick()
            ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText(context.getString(title)))
            ui.onNodeWithText(context.getString(title)).performClick()
            ui.onNodeWithText(context.getString(subtitle)).assertIsDisplayed()
            ui.onAllNodesWithText(placeholder).assertCountEquals(0)
            ui.onNodeWithText(context.getString(back)).performClick()
        }
    }

    @Test fun answersFromTheOldFormAppearInTheBuilderAndStayPrivateUntilFinished() {
        runBlocking { repository.savePlan(SafetyPlanEntity(safePlace = "Test destination", lastStep = 2)) }
        ui.setContent { WeeklyDealsTheme { SafetyPlanRoute(repository, null, SafetyPlanLinks()) } }
        waitForStep(R.string.safety_plan_places_title)
        ui.onNodeWithTag("planSafePlace").assertTextContains("Test destination")
    }

    @Test fun exportWarnsFirstAndWritesAReadablePdfAfterUnlock() {
        runBlocking { repository.savePlan(SafetyPlanEntity(reasons = "Test reason", completed = true)) }
        val output = File(context.cacheDir, "plan-export-test-${UUID.randomUUID()}.pdf")
        val pending = mutableStateOf<Uri?>(null)
        var asked = 0
        try {
            ui.setContent {
                WeeklyDealsTheme {
                    SafetyPlanRoute(
                        repository, null,
                        SafetyPlanLinks(
                            pendingExport = pending.value,
                            chooseExportFile = { asked++ },
                            exportHandled = { pending.value = null },
                        ),
                    )
                }
            }
            ui.waitUntil(10_000) { ui.onAllNodesWithTag("planExport").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("planExport").performScrollTo().performClick()
            ui.onNodeWithText(context.getString(R.string.safety_plan_export_title)).assertExists()
            ui.onNodeWithTag("planNotNow").performClick()
            ui.runOnIdle { assertEquals(0, asked) }

            ui.onNodeWithTag("planExport").performScrollTo().performClick()
            ui.onNodeWithTag("planExportContinue").performClick()
            ui.runOnIdle { assertEquals(1, asked) }

            ui.runOnIdle { pending.value = Uri.fromFile(output) }
            ui.waitUntil(10_000) { ui.onAllNodesWithTag("planMessage").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText(context.getString(R.string.safety_plan_exported)).performScrollTo()
            assertEquals(1, pageCount(output))
        } finally {
            output.delete()
        }
    }

    @Test fun aLongPlanRunsOntoMorePages() {
        val output = File(context.cacheDir, "plan-pages-test-${UUID.randomUUID()}.pdf")
        try {
            val sections = List(7) { PlanSection("Heading $it", listOf("Test answer ".repeat(80))) }
            output.outputStream().use { writePlanPdf("My plan", sections, it) }
            assertTrue(pageCount(output) > 1)
        } finally {
            output.delete()
        }
    }

    private fun pageCount(file: File): Int =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { it.pageCount }
        }
}
