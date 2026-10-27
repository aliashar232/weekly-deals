package ca.weeklydeals.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.MedicalInfoEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import ca.weeklydeals.app.data.repository.PreparationRepository
import ca.weeklydeals.app.ui.preparation.PreparationRoute
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PreparationTest {
    @get:Rule val ui = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val filename = "preparation-test-${UUID.randomUUID()}.db"
    private val key = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
    private lateinit var db: DealsDatabase
    @Before fun setUp() { db = DealsDatabase.open(context, key, filename) }
    @After fun tearDown() { db.close(); context.deleteDatabase(filename); key.fill(0) }

    @Test fun medicalFormDefaultsPrivateAndSavesExplicitConsent() {
        val repository = PreparationRepository(db.preparationDao)
        ui.setContent { WeeklyDealsTheme { PreparationRoute(repository, true) } }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("medicalAllergies").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("attachMedicalToAlerts").performScrollTo().assertIsOff()
        ui.onNodeWithTag("medicalAllergies").performScrollTo().performTextInput("Test allergy")
        ui.onNodeWithTag("saveMedical").performScrollTo().performClick()
        ui.waitUntil(10_000) { runBlocking { db.preparationDao.medical()?.allergies == "Test allergy" } }
        assertNull(runBlocking { repository.medicalForAlert() })
        ui.onNodeWithTag("attachMedicalToAlerts").performScrollTo().performClick()
        ui.onNodeWithTag("saveMedical").performScrollTo().performClick()
        ui.waitUntil(10_000) { runBlocking { db.preparationDao.medical()?.attachToAlerts == true } }
        assertEquals(mapOf("allergies" to "Test allergy"), runBlocking { repository.medicalForAlert() })
    }

    @Test fun safetyPlanFormSavesTextAndChecklist() {
        val repository = PreparationRepository(db.preparationDao)
        ui.setContent { WeeklyDealsTheme { PreparationRoute(repository, false) } }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("planSafePlace").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("planSafePlace").performScrollTo().performTextInput("Test destination")
        ui.onNodeWithTag("planCheck-phone").performScrollTo().performClick()
        ui.onNodeWithTag("saveSafetyPlan").performScrollTo().performClick()
        ui.waitUntil(10_000) { runBlocking { db.preparationDao.observePlan().first()?.safePlace == "Test destination" } }
        assertEquals(setOf("phone"), runBlocking { db.preparationDao.observePlan().first()!!.checkedItems })
    }

    @Test fun medicalAndPlanSurviveEncryptedStoreReopenWithoutPlaintext() = runBlocking {
        val repository = PreparationRepository(db.preparationDao)
        val marker = "private-marker-${UUID.randomUUID()}"
        val medical = MedicalInfoEntity(allergies = marker)
        val plan = SafetyPlanEntity(safePlace = marker, checkedItems = setOf("phone", "keys"))
        repository.saveMedical(medical)
        repository.savePlan(plan)
        db.close()
        assertFalse(context.getDatabasePath(filename).readBytes().toString(Charsets.ISO_8859_1).contains(marker))
        db = DealsDatabase.open(context, key, filename)
        assertEquals(medical, db.preparationDao.medical())
        assertEquals(plan, db.preparationDao.observePlan().first())
        assertNull(PreparationRepository(db.preparationDao).medicalForAlert())
    }
}
