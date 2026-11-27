package ca.weeklydeals.app.ui.codesign

import ca.weeklydeals.app.data.codesign.CoDesignAnswer
import ca.weeklydeals.app.data.codesign.CoDesignAnswers
import ca.weeklydeals.app.data.codesign.CoDesignSteps
import ca.weeklydeals.app.data.codesign.InMemoryCoDesignStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class CoDesignViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `restores saved step and answers on init`() = runTest {
        val store = InMemoryCoDesignStore(
            CoDesignAnswers(currentStepIndex = 2)
                .withChoice("duress", 1)
                .withNote("duress", "Plain notes feels safest"),
        )
        val vm = CoDesignViewModel(store)
        advanceUntilIdle()

        assertTrue(vm.state.value.loaded)
        assertEquals(2, vm.state.value.stepIndex)
        assertEquals("duress", vm.state.value.currentStep.id)
        assertEquals(1, vm.state.value.answers.answerFor("duress").choiceIndex)
        assertEquals("Plain notes feels safest", vm.state.value.answers.answerFor("duress").note)
    }

    @Test
    fun `selectChoice, updateNote, navigation, and clearSession autosave`() = runTest {
        val store = InMemoryCoDesignStore()
        val vm = CoDesignViewModel(store)
        advanceUntilIdle()

        vm.selectChoice("disguise", 2)
        vm.updateNote("disguise", "Calculator cover is common")
        advanceUntilIdle()

        assertEquals(2, store.load().answerFor("disguise").choiceIndex)
        assertEquals("Calculator cover is common", store.load().answerFor("disguise").note)

        // Tapping same choice deselects it.
        vm.selectChoice("disguise", 2)
        advanceUntilIdle()
        assertNull(vm.state.value.answers.answerFor("disguise").choiceIndex)

        // Selecting "Something else" works.
        vm.selectChoice("disguise", CoDesignAnswer.OTHER_CHOICE)
        vm.next()
        advanceUntilIdle()
        assertEquals(1, vm.state.value.stepIndex)
        assertEquals(1, store.load().currentStepIndex)

        // Skip advances to step 2; back returns to step 1.
        vm.skip()
        assertEquals(2, vm.state.value.stepIndex)
        vm.back()
        assertEquals(1, vm.state.value.stepIndex)

        // Reaching last step and pressing next shows summary.
        vm.jumpToStep(CoDesignSteps.all.lastIndex)
        assertFalse(vm.state.value.showSummary)
        vm.next()
        assertTrue(vm.state.value.showSummary)

        // Clear resets state and store.
        vm.clearSession()
        advanceUntilIdle()
        assertEquals(0, vm.state.value.stepIndex)
        assertFalse(vm.state.value.showSummary)
        assertTrue(vm.state.value.answers.isEmpty())
        assertTrue(store.load().isEmpty())
    }
}
