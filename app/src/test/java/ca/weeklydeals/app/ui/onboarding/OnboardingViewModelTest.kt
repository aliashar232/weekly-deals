package ca.weeklydeals.app.ui.onboarding

import ca.weeklydeals.app.data.onboarding.OnboardingProgress
import ca.weeklydeals.app.data.onboarding.OnboardingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Backlog #56: staged setup that resumes where the survivor stopped and saves every answer locally. */
@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeOnboardingRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): OnboardingViewModel = OnboardingViewModel(repository, autosaveDelayMillis = 1_000L).also { runCurrent() }

    @Test
    fun `a new account starts setup at the first step`() = runTest(dispatcher) {
        val vm = viewModel()

        assertEquals(OnboardingPhase.Setup, vm.state.value.phase)
        assertEquals(OnboardingStep.Situation, vm.state.value.step)
        assertEquals(1, vm.state.value.stepNumber)
    }

    @Test
    fun `a finished or existing account goes straight to the dashboard`() = runTest(dispatcher) {
        repository.progress = OnboardingProgress(finished = true)

        assertEquals(OnboardingPhase.Finished, viewModel().state.value.phase)
    }

    @Test
    fun `setup saved for later shows the resume card, and continue reopens it at the same step`() = runTest(dispatcher) {
        repository.progress = OnboardingProgress(step = 2, savedForLater = true)
        val vm = viewModel()
        assertEquals(OnboardingPhase.SavedForLater, vm.state.value.phase)
        assertEquals(OnboardingStep.Contacts, vm.state.value.step)

        vm.onResume()
        runCurrent()

        assertEquals(OnboardingPhase.Setup, vm.state.value.phase)
        assertEquals(false, repository.progress.savedForLater)
    }

    @Test
    fun `progress that cannot be read never blocks the survivor`() = runTest(dispatcher) {
        repository.failLoad = true

        assertEquals(OnboardingPhase.Unavailable, viewModel().state.value.phase)
    }

    /** The 56 demo: two steps, Quick Exit, unlock again and setup resumes at step three. */
    @Test
    fun `after two steps a new session resumes at step three with the answers kept`() = runTest(dispatcher) {
        val first = viewModel()
        first.onSituationChanged("Test situation")
        first.onNext()
        runCurrent()
        first.onDocumentToggled("id")
        runCurrent()
        first.onNext()
        runCurrent()

        val afterUnlock = viewModel()

        assertEquals(OnboardingPhase.Setup, afterUnlock.state.value.phase)
        assertEquals(OnboardingStep.Contacts, afterUnlock.state.value.step)
        assertEquals(3, afterUnlock.state.value.stepNumber)
        assertEquals("Test situation", afterUnlock.state.value.situation)
        assertEquals(setOf("id"), afterUnlock.state.value.checkedDocuments)
    }

    @Test
    fun `typing is saved about a second after it stops, not on every key`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onSituationChanged("T")
        vm.onSituationChanged("Te")
        advanceTimeBy(500)
        vm.onSituationChanged("Test")
        advanceTimeBy(999)
        runCurrent()
        assertTrue(repository.situations.isEmpty())

        advanceTimeBy(2)
        runCurrent()

        assertEquals(listOf("Test"), repository.situations)
    }

    @Test
    fun `next saves typing that was still waiting`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onSituationChanged("Unsaved yet")

        vm.onNext()
        runCurrent()

        assertEquals(listOf("Unsaved yet"), repository.situations)
        assertEquals(OnboardingStep.Documents, vm.state.value.step)
    }

    @Test
    fun `skip moves on without saving what was typed on that step`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onSituationChanged("Changed my mind")

        vm.onSkip()
        advanceTimeBy(5_000)
        runCurrent()

        assertTrue(repository.situations.isEmpty())
        assertEquals(1, repository.progress.step)
    }

    @Test
    fun `save for later keeps the answer and the step, and closes setup`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onNext()
        runCurrent()
        vm.onDocumentNotesChanged("In the blue folder")

        vm.onSaveForLater()
        runCurrent()

        assertEquals(OnboardingPhase.SavedForLater, vm.state.value.phase)
        assertEquals(OnboardingProgress(step = 1, savedForLater = true), repository.progress.copy(checkedDocuments = emptySet(), documentNotes = ""))
        assertEquals("In the blue folder", repository.documents.last().second)
    }

    @Test
    fun `ticking a document saves at once`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onDocumentToggled("custody")
        runCurrent()
        vm.onDocumentToggled("custody")
        runCurrent()

        assertEquals(listOf(setOf("custody") to "", emptySet<String>() to ""), repository.documents)
    }

    @Test
    fun `back returns to the previous step and saves it`() = runTest(dispatcher) {
        repository.progress = OnboardingProgress(step = 2)
        val vm = viewModel()

        vm.onBack()
        runCurrent()

        assertEquals(OnboardingStep.Documents, vm.state.value.step)
        assertEquals(1, repository.progress.step)
    }

    @Test
    fun `a contact needs a name, a complete phone number and a relationship`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onAddContact()
        assertEquals(OnboardingViewModel.MSG_NAME_NEEDED, vm.state.value.contactError)

        vm.onContactNameChanged("Sam Rivera")
        vm.onContactPhoneChanged("555")
        vm.onAddContact()
        assertEquals(OnboardingViewModel.MSG_PHONE_INVALID, vm.state.value.contactError)

        vm.onContactPhoneChanged("780-555-0142")
        vm.onAddContact()
        assertEquals(OnboardingViewModel.MSG_RELATIONSHIP_NEEDED, vm.state.value.contactError)
        assertTrue(repository.contacts.isEmpty())
    }

    @Test
    fun `an added contact is saved and the form clears for the next one`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onContactNameChanged("Sam Rivera")
        vm.onContactPhoneChanged("780-555-0142")
        vm.onContactRelationshipChanged("Friend")

        vm.onAddContact()
        runCurrent()

        assertEquals(listOf(Triple("Sam Rivera", "780-555-0142", "Friend")), repository.contacts)
        assertEquals(listOf("Sam Rivera"), vm.state.value.contactNames)
        assertEquals("", vm.state.value.contactName)
        assertNull(vm.state.value.contactError)
    }

    @Test
    fun `setup stops offering more after three contacts`() = runTest(dispatcher) {
        repository.contactNames = mutableListOf("A Test", "B Test", "C Test")
        val vm = viewModel()

        vm.onContactNameChanged("D Test")
        vm.onContactPhoneChanged("780-555-0143")
        vm.onContactRelationshipChanged("Friend")
        vm.onAddContact()
        runCurrent()

        assertEquals(false, vm.state.value.canAddContact)
        assertTrue(repository.contacts.isEmpty())
    }

    @Test
    fun `a contact that cannot be saved says so and keeps the form`() = runTest(dispatcher) {
        repository.failAddContact = true
        val vm = viewModel()
        vm.onContactNameChanged("Sam Rivera")
        vm.onContactPhoneChanged("780-555-0142")
        vm.onContactRelationshipChanged("Friend")

        vm.onAddContact()
        runCurrent()

        assertEquals(OnboardingViewModel.MSG_CONTACT_NOT_SAVED, vm.state.value.contactError)
        assertEquals("Sam Rivera", vm.state.value.contactName)
    }

    @Test
    fun `finishing marks setup done for good`() = runTest(dispatcher) {
        repository.progress = OnboardingProgress(step = 3)
        val vm = viewModel()
        assertEquals(OnboardingStep.Done, vm.state.value.step)

        vm.onFinish()
        runCurrent()

        assertEquals(OnboardingPhase.Finished, vm.state.value.phase)
        assertEquals(true, repository.progress.finished)
        assertEquals(OnboardingPhase.Finished, viewModel().state.value.phase)
    }

    @Test
    fun `a save that fails after Quick Exit locked the database shows a quiet message and no crash`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.failWrites = true

        vm.onSituationChanged("Test")
        vm.onNext()
        runCurrent()

        assertEquals(OnboardingViewModel.MSG_NOT_SAVED, vm.state.value.message)
    }

    private class FakeOnboardingRepository : OnboardingRepository {
        var progress = OnboardingProgress()
        var failLoad = false
        var failWrites = false
        var failAddContact = false
        val situations = mutableListOf<String>()
        val documents = mutableListOf<Pair<Set<String>, String>>()
        val contacts = mutableListOf<Triple<String, String, String>>()
        var contactNames = mutableListOf<String>()
        private var situation = ""

        override suspend fun load(): OnboardingProgress {
            if (failLoad) throw IllegalStateException("closed")
            return progress.copy(situationSummary = situation)
        }

        override suspend fun saveProgress(progress: OnboardingProgress) {
            if (failWrites) throw IllegalStateException("closed")
            this.progress = this.progress.copy(step = progress.step, finished = progress.finished, savedForLater = progress.savedForLater)
        }

        override suspend fun saveSituation(text: String) {
            if (failWrites) throw IllegalStateException("closed")
            situations += text
            situation = text
        }

        override suspend fun saveDocuments(checked: Set<String>, notes: String) {
            if (failWrites) throw IllegalStateException("closed")
            documents += checked to notes
            progress = progress.copy(checkedDocuments = checked, documentNotes = notes)
        }

        override suspend fun contactNames(): List<String> = contactNames.toList()

        override suspend fun addContact(name: String, phone: String, relationship: String) {
            if (failAddContact) throw IllegalStateException("closed")
            contacts += Triple(name, phone, relationship)
            contactNames += name
        }
    }
}
