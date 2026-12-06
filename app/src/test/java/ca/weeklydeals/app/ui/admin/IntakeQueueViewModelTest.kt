package ca.weeklydeals.app.ui.admin

import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.checkin.Answer
import ca.weeklydeals.app.data.checkin.FakeIntakeRepository
import ca.weeklydeals.app.data.checkin.Intake
import ca.weeklydeals.app.data.checkin.IntakeRepository
import ca.weeklydeals.app.data.checkin.IntakeStatus
import ca.weeklydeals.app.data.checkin.PlanCard
import ca.weeklydeals.app.data.checkin.RuleResult
import ca.weeklydeals.app.data.checkin.SafeContact
import ca.weeklydeals.app.data.checkin.SafetyRules
import ca.weeklydeals.app.data.checkin.Tier
import ca.weeklydeals.app.ui.text.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IntakeQueueViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = androidx.lifecycle.ViewModelStore()
    private var stored = 0
    private val now = 1_800_000_000_000L
    private val hour = 60 * 60 * 1000L

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun intake(id: String, tier: Tier, ageMs: Long, status: IntakeStatus = IntakeStatus.NEW) = Intake(
        id = id,
        answers = mapOf(1 to Answer.NO),
        ruleResult = RuleResult(tier, emptyList(), emptyList()),
        safeContact = SafeContact(SafeContact.Mode.NONE),
        status = status,
        createdAt = now - ageMs,
    )

    /** Emits whatever list the test sets, unsorted, and records every write. */
    private class RecordingRepository(initial: List<Intake>) : IntakeRepository {
        val queue = MutableStateFlow(initial)
        val calls = mutableListOf<String>()
        override suspend fun submit(answers: Map<Int, Answer>, ruleResult: RuleResult, safeContact: SafeContact) = error("not used")
        override suspend fun updateSafeContact(intakeId: String, safeContact: SafeContact) = error("not used")
        override fun observeQueue(): Flow<List<Intake>> = queue
        override suspend fun claim(intakeId: String, staffId: String): Intake? {
            calls += "claim:$intakeId:$staffId"
            return change(intakeId) { it.copy(status = IntakeStatus.CLAIMED, claimedBy = staffId) }
        }
        override suspend fun setStatus(intakeId: String, status: IntakeStatus): Intake? {
            calls += "status:$intakeId:$status"
            return change(intakeId) { it.copy(status = status) }
        }
        override suspend fun raiseTier(intakeId: String, requested: Tier): Intake? {
            calls += "raise:$intakeId:$requested"
            return change(intakeId) { it.copy(ruleResult = it.ruleResult.copy(tier = SafetyRules.raise(it.ruleResult.tier, requested))) }
        }
        private fun change(id: String, block: (Intake) -> Intake): Intake? {
            val old = queue.value.firstOrNull { it.id == id } ?: return null
            val new = block(old)
            queue.value = queue.value.map { if (it.id == id) new else it }
            return new
        }
    }

    private fun viewModel(repository: IntakeRepository) =
        IntakeQueueViewModel(repository, staffId = "staff-1").also {
            store.put("vm${stored++}", it)
            it.start()
        }

    @Test
    fun `queue is sorted urgent then priority then standard, oldest first in a tier`() = runTest(dispatcher) {
        val repository = RecordingRepository(
            listOf(
                intake("standard-old", Tier.STANDARD, 5 * hour),
                intake("urgent-new", Tier.URGENT, 1 * hour),
                intake("priority", Tier.PRIORITY, 2 * hour),
                intake("urgent-old", Tier.URGENT, 3 * hour),
            ),
        )
        val vm = viewModel(repository)
        advanceUntilIdle()

        assertEquals(listOf("urgent-old", "urgent-new", "priority", "standard-old"), vm.state.value.intakes.map { it.id })
    }

    @Test
    fun `a new urgent intake appears at the top without a refresh`() = runTest(dispatcher) {
        val repository = RecordingRepository(listOf(intake("priority", Tier.PRIORITY, hour)))
        val vm = viewModel(repository)
        advanceUntilIdle()

        repository.queue.value = repository.queue.value + intake("urgent", Tier.URGENT, 0)
        advanceUntilIdle()

        assertEquals("urgent", vm.state.value.intakes.first().id)
    }

    @Test
    fun `overdue only for urgent intakes unclaimed for more than two hours`() {
        val over = 2 * hour + 1
        assertTrue(IntakeQueueViewModel.isOverdue(intake("a", Tier.URGENT, over), now))
        assertFalse(IntakeQueueViewModel.isOverdue(intake("b", Tier.URGENT, 2 * hour), now))
        assertFalse(IntakeQueueViewModel.isOverdue(intake("c", Tier.URGENT, over, IntakeStatus.CLAIMED), now))
        assertFalse(IntakeQueueViewModel.isOverdue(intake("d", Tier.PRIORITY, 10 * hour), now))
    }

    @Test
    fun `raising to a lower or equal tier never reaches the store`() = runTest(dispatcher) {
        val repository = RecordingRepository(listOf(intake("p", Tier.PRIORITY, hour)))
        val vm = viewModel(repository)
        advanceUntilIdle()

        vm.raiseTier("p", Tier.STANDARD)
        vm.raiseTier("p", Tier.PRIORITY)
        advanceUntilIdle()

        assertTrue(repository.calls.isEmpty())
        assertEquals(Tier.PRIORITY, vm.state.value.intakes.single().ruleResult.tier)
        assertEquals(UiText.Resource(R.string.intake_tier_only_up), vm.state.value.message)
    }

    @Test
    fun `raising to a higher tier is saved and moves the intake up the queue`() = runTest(dispatcher) {
        val repository = RecordingRepository(listOf(intake("u", Tier.URGENT, hour), intake("s", Tier.STANDARD, 3 * hour)))
        val vm = viewModel(repository)
        advanceUntilIdle()

        vm.raiseTier("s", Tier.URGENT)
        advanceUntilIdle()

        assertEquals(listOf("raise:s:URGENT"), repository.calls)
        assertEquals(listOf("s", "u"), vm.state.value.intakes.map { it.id })
    }

    @Test
    fun `only higher tiers are offered`() {
        assertEquals(listOf(Tier.PRIORITY, Tier.URGENT), IntakeQueueViewModel.higherTiers(Tier.STANDARD))
        assertEquals(listOf(Tier.URGENT), IntakeQueueViewModel.higherTiers(Tier.PRIORITY))
        assertTrue(IntakeQueueViewModel.higherTiers(Tier.URGENT).isEmpty())
    }

    @Test
    fun `claim then contacted then closed, in that order only`() = runTest(dispatcher) {
        val repository = RecordingRepository(listOf(intake("u", Tier.URGENT, hour)))
        val vm = viewModel(repository)
        advanceUntilIdle()

        vm.markContacted("u")
        advanceUntilIdle()
        assertTrue("cannot mark contacted before claiming", repository.calls.isEmpty())

        vm.claim("u")
        advanceUntilIdle()
        vm.claim("u")
        advanceUntilIdle()
        vm.markContacted("u")
        advanceUntilIdle()
        vm.close("u")
        advanceUntilIdle()
        vm.close("u")
        advanceUntilIdle()

        assertEquals(listOf("claim:u:staff-1", "status:u:CONTACTED", "status:u:CLOSED"), repository.calls)
        val final = vm.state.value.intakes.single()
        assertEquals(IntakeStatus.CLOSED, final.status)
        assertEquals("staff-1", final.claimedBy)
    }

    @Test
    fun `a failed write shows an honest message`() = runTest(dispatcher) {
        val repository = object : IntakeRepository by RecordingRepository(listOf(intake("u", Tier.URGENT, hour))) {
            override suspend fun claim(intakeId: String, staffId: String): Intake? = error("offline")
        }
        val vm = viewModel(repository)
        advanceUntilIdle()

        vm.claim("u")
        advanceUntilIdle()

        assertEquals(UiText.Resource(R.string.intake_action_failed), vm.state.value.message)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun `stopping clears every intake from memory`() = runTest(dispatcher) {
        val vm = viewModel(RecordingRepository(listOf(intake("u", Tier.URGENT, hour))))
        advanceUntilIdle()
        vm.select("u")

        vm.stop()

        assertTrue(vm.state.value.intakes.isEmpty())
        assertNull(vm.state.value.selectedId)
    }

    @Test
    fun `works with saad's fake repository and its sample data`() = runTest(dispatcher) {
        val vm = viewModel(FakeIntakeRepository(now = { now }))
        advanceUntilIdle()

        assertEquals(listOf(Tier.URGENT, Tier.PRIORITY, Tier.STANDARD), vm.state.value.intakes.map { it.ruleResult.tier })
        val urgent = vm.state.value.intakes.first()
        assertEquals(listOf(PlanCard.CRISIS_MEDICAL), urgent.ruleResult.cards)
        vm.claim(urgent.id)
        advanceUntilIdle()
        assertEquals("staff-1", vm.state.value.intakes.first().claimedBy)
    }
}
