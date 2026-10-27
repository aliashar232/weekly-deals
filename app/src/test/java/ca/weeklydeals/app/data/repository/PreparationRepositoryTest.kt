package ca.weeklydeals.app.data.repository

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.MedicalInfoEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PreparationRepositoryTest {
    private lateinit var db: DealsDatabase
    private lateinit var repository: PreparationRepository
    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java).allowMainThreadQueries().build()
        repository = PreparationRepository(db.preparationDao)
    }
    @After fun tearDown() { db.close() }
    @Test fun medicalIsPrivateUnlessExplicitlyEnabled() = runTest {
        repository.saveMedical(MedicalInfoEntity(allergies = "Test allergy", conditions = "Test condition"))
        assertNull(repository.medicalForAlert())
        repository.saveMedical(repository.observeMedical().first()!!.copy(attachToAlerts = true))
        assertEquals(mapOf("allergies" to "Test allergy", "conditions" to "Test condition"), repository.medicalForAlert())
        repository.saveMedical(repository.observeMedical().first()!!.copy(attachToAlerts = false))
        assertNull(repository.medicalForAlert())
    }
    @Test fun emptyMedicalInfoIsNeverAttached() = runTest {
        repository.saveMedical(MedicalInfoEntity(attachToAlerts = true))
        assertNull(repository.medicalForAlert())
    }
    @Test fun safetyPlanStoresCheckedAndUncheckedItemsWithoutChangingMedicalOrProfile() = runTest {
        val medical = MedicalInfoEntity(notes = "Private test")
        repository.saveMedical(medical)
        val plan = SafetyPlanEntity(safePlace = "Test destination", checkedItems = setOf("phone", "keys"))
        repository.savePlan(plan)
        assertEquals(plan, repository.observePlan().first())
        repository.savePlan(plan.copy(checkedItems = setOf("phone")))
        assertEquals(setOf("phone"), repository.observePlan().first()!!.checkedItems)
        assertEquals(medical, repository.observeMedical().first())
        assertNull(db.profileDao.get())
    }
    @Test(expected = IllegalArgumentException::class) fun invalidChecklistCannotOverwriteSavedPlan() = runTest {
        repository.savePlan(SafetyPlanEntity(checkedItems = setOf("unknown")))
    }
    @Test(expected = IllegalArgumentException::class) fun oversizedMedicalTextIsRejected() = runTest {
        repository.saveMedical(MedicalInfoEntity(notes = "x".repeat(1001)))
    }
}
