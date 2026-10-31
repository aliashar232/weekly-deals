package ca.weeklydeals.app.ui.preparation

import ca.weeklydeals.app.data.local.dao.PreparationDao
import ca.weeklydeals.app.data.local.entity.ContactEntity
import ca.weeklydeals.app.data.local.entity.MedicalInfoEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanContactEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import ca.weeklydeals.app.data.repository.PreparationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakePreparationDao(plan: SafetyPlanEntity? = null) : PreparationDao {
    var savedPlan: SafetyPlanEntity? = plan
    var saves = 0
    var failSaves = false
    var failLoad = false
    private val contacts = MutableStateFlow(emptyList<SafetyPlanContactEntity>())

    override fun observeMedical(): Flow<MedicalInfoEntity?> = flowOf(null)
    override suspend fun medical(): MedicalInfoEntity? = null
    override fun observePlan(): Flow<SafetyPlanEntity?> = flowOf(savedPlan)
    override suspend fun plan(): SafetyPlanEntity? {
        check(!failLoad)
        return savedPlan
    }
    override fun observePlanContacts(): Flow<List<SafetyPlanContactEntity>> = contacts.map { it.sortedBy(SafetyPlanContactEntity::position) }
    override suspend fun planContacts() = contacts.value
    override suspend fun savePlanContact(value: SafetyPlanContactEntity) {
        contacts.value = contacts.value + value
    }
    override suspend fun deletePlanContact(id: String) {
        contacts.value = contacts.value.filterNot { it.id == id }
    }
    override suspend fun saveMedical(value: MedicalInfoEntity) = Unit
    override suspend fun savePlan(value: SafetyPlanEntity) {
        check(!failSaves)
        saves++
        savedPlan = value
    }
}

private fun trusted(id: String, name: String, phone: String) =
    ContactEntity(id = id, name = name, phoneE164 = phone, relationship = "Friend")

@OptIn(ExperimentalCoroutinesApi::class)
class SafetyPlanViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun model(dao: FakePreparationDao, people: Flow<List<ContactEntity>> = flowOf(emptyList())) =
        SafetyPlanViewModel(PreparationRepository(dao), people)

    @Test fun `a new plan starts the builder on the first step`() = runTest(dispatcher) {
        val vm = model(FakePreparationDao())
        assertTrue(vm.state.value.loading)
        advanceUntilIdle()
        assertFalse(vm.state.value.loading)
        assertEquals(SafetyPlanStep.WARNING_SIGNS, vm.state.value.step)
        assertFalse(vm.state.value.showPlan)
    }

    @Test fun `typing saves on its own once the typing pauses`() = runTest(dispatcher) {
        val dao = FakePreparationDao()
        val vm = model(dao)
        advanceUntilIdle()
        vm.edit { copy(warningSigns = "T") }
        advanceTimeBy(SafetyPlanViewModel.SAVE_DELAY_MS - 1)
        vm.edit { copy(warningSigns = "Test") }
        advanceTimeBy(SafetyPlanViewModel.SAVE_DELAY_MS - 1)
        assertEquals(0, dao.saves)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(1, dao.saves)
        assertEquals("Test", dao.savedPlan?.warningSigns)
    }

    @Test fun `moving between steps saves at once and resumes where it left off`() = runTest(dispatcher) {
        val dao = FakePreparationDao()
        val vm = model(dao)
        advanceUntilIdle()
        vm.edit { copy(warningSigns = "Test") }
        vm.next()
        runCurrent()
        assertEquals(1, dao.saves)
        assertEquals(1, dao.savedPlan?.lastStep)
        assertEquals("Test", dao.savedPlan?.warningSigns)

        val reopened = model(dao)
        advanceUntilIdle()
        assertEquals(SafetyPlanStep.IN_THE_MOMENT, reopened.state.value.step)
    }

    @Test fun `steps stop at the first and last`() = runTest(dispatcher) {
        val vm = model(FakePreparationDao())
        advanceUntilIdle()
        vm.back()
        assertEquals(0, vm.state.value.stepIndex)
        repeat(SafetyPlanStep.entries.size + 2) { vm.next() }
        assertEquals(SafetyPlanStep.REASONS, vm.state.value.step)
    }

    @Test fun `finishing shows the plan next time and editing returns to the builder`() = runTest(dispatcher) {
        val dao = FakePreparationDao()
        val vm = model(dao)
        advanceUntilIdle()
        vm.finish()
        advanceUntilIdle()
        assertTrue(vm.state.value.showPlan)
        assertEquals(true, dao.savedPlan?.completed)

        val reopened = model(dao)
        advanceUntilIdle()
        assertTrue(reopened.state.value.showPlan)
        reopened.startEditing()
        assertFalse(reopened.state.value.showPlan)
        assertEquals(SafetyPlanStep.WARNING_SIGNS, reopened.state.value.step)
    }

    @Test fun `an answer over the limit stays on the step and is not lost`() = runTest(dispatcher) {
        val dao = FakePreparationDao()
        val vm = model(dao)
        advanceUntilIdle()
        val long = "x".repeat(1001)
        vm.edit { copy(warningSigns = long) }
        vm.next()
        vm.finish()
        assertEquals(SafetyPlanMessage.TOO_LONG, vm.state.value.message)
        assertEquals(SafetyPlanStep.WARNING_SIGNS, vm.state.value.step)
        assertEquals(long, vm.state.value.plan.warningSigns)
        assertFalse(vm.state.value.plan.completed)
    }

    @Test fun `a failed save keeps the draft and says so`() = runTest(dispatcher) {
        val dao = FakePreparationDao()
        val vm = model(dao)
        advanceUntilIdle()
        dao.failSaves = true
        vm.edit { copy(reasons = "Test") }
        advanceUntilIdle()
        assertEquals(SafetyPlanMessage.SAVE_FAILED, vm.state.value.message)
        assertEquals("Test", vm.state.value.plan.reasons)
    }

    @Test fun `a plan that can't load shows the failure`() = runTest(dispatcher) {
        val vm = model(FakePreparationDao().apply { failLoad = true })
        advanceUntilIdle()
        assertTrue(vm.state.value.loadFailed)
    }

    @Test fun `trusted contacts can be added once and removed`() = runTest(dispatcher) {
        val morgan = trusted("t1", "Morgan Test", "+15555550123")
        val vm = model(FakePreparationDao(), flowOf(listOf(morgan, trusted("t2", "Riley Test", "+15555550124"))))
        advanceUntilIdle()
        assertEquals(2, vm.state.value.availableTrusted.size)

        vm.addContact(morgan.name, morgan.phoneE164)
        vm.addContact(morgan.name, morgan.phoneE164)
        advanceUntilIdle()
        assertEquals(listOf("Morgan Test"), vm.state.value.contacts.map { it.name })
        assertEquals(listOf("t2"), vm.state.value.availableTrusted.map { it.id })

        vm.removeContact(vm.state.value.contacts.single().id)
        advanceUntilIdle()
        assertTrue(vm.state.value.contacts.isEmpty())
    }

    @Test fun `a contact with no usable number reports a failure`() = runTest(dispatcher) {
        val vm = model(FakePreparationDao())
        advanceUntilIdle()
        vm.addContact("Morgan Test", "no number")
        advanceUntilIdle()
        assertEquals(SafetyPlanMessage.CONTACT_FAILED, vm.state.value.message)
        assertTrue(vm.state.value.contacts.isEmpty())
    }

    @Test fun `export reports its result and editing clears it`() = runTest(dispatcher) {
        val vm = model(FakePreparationDao())
        advanceUntilIdle()
        vm.exportFinished(true)
        assertEquals(SafetyPlanMessage.EXPORTED, vm.state.value.message)
        vm.exportFinished(false)
        assertEquals(SafetyPlanMessage.EXPORT_FAILED, vm.state.value.message)
        vm.edit { copy(reasons = "Test") }
        assertNull(vm.state.value.message)
    }

    @Test fun `a contact change after the store closes does not crash`() = runTest(dispatcher) {
        val failing = flow<List<ContactEntity>> { error("closed") }
        val vm = model(FakePreparationDao(), failing)
        advanceUntilIdle()
        assertTrue(vm.state.value.loadFailed)
    }
}
