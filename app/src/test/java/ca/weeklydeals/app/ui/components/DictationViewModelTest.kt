package ca.weeklydeals.app.ui.components

import app.cash.turbine.test
import ca.weeklydeals.app.data.speech.DictationFailure
import ca.weeklydeals.app.data.speech.DictationListener
import ca.weeklydeals.app.data.speech.SpeechDictation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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

private class FakeDictation(
    private val availability: () -> Boolean = { true },
    private val onStart: () -> Unit = {},
) : SpeechDictation {
    var listener: DictationListener? = null
    var language: String? = null
    var starts = 0
    var stops = 0
    var cancels = 0

    override fun isAvailable() = availability()

    override fun start(languageTag: String, listener: DictationListener) {
        onStart()
        starts++
        language = languageTag
        this.listener = listener
    }

    override fun stop() {
        stops++
    }

    override fun cancel() {
        cancels++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DictationViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun `spoken text follows what was already typed`() {
        assertEquals("hello", appendSpoken("", "hello"))
        assertEquals("hello", appendSpoken("   ", "hello"))
        assertEquals("I am safe", appendSpoken("I am", "safe"))
        assertEquals("I am safe", appendSpoken("I am ", "safe"))
        assertEquals("one\ntwo", appendSpoken("one\n", "two"))
    }

    @Test fun `live text builds on the original draft and ends on the final text`() = runTest(dispatcher) {
        val speech = FakeDictation()
        val vm = DictationViewModel(speech)
        vm.text.test {
            vm.start("chat", "Hi", "en-CA")
            assertEquals("en-CA", speech.language)
            assertEquals(DictationState("chat", listening = true), vm.state.value)
            speech.listener!!.onPartial("I am")
            assertEquals(DictatedText("chat", "Hi I am"), awaitItem())
            speech.listener!!.onPartial("I am safe")
            assertEquals(DictatedText("chat", "Hi I am safe"), awaitItem())
            speech.listener!!.onFinal("I am safe now")
            assertEquals(DictatedText("chat", "Hi I am safe now"), awaitItem())
            assertEquals(DictationState(), vm.state.value)
        }
    }

    @Test fun `stop keeps listening state until the final text arrives`() = runTest(dispatcher) {
        val speech = FakeDictation()
        val vm = DictationViewModel(speech)
        vm.text.test {
            vm.start("chat", "", "en-CA")
            vm.stop()
            assertEquals(1, speech.stops)
            assertTrue(vm.state.value.listening)
            speech.listener!!.onFinal("done")
            assertEquals("done", awaitItem().value)
            assertFalse(vm.state.value.listening)
        }
    }

    @Test fun `a final text that never comes does not leave the field locked`() = runTest(dispatcher) {
        val speech = FakeDictation()
        val vm = DictationViewModel(speech)
        vm.start("chat", "", "en-CA")
        vm.stop()
        advanceTimeBy(DictationViewModel.STOP_TIMEOUT_MS - 1)
        assertTrue(vm.state.value.listening)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(DictationState(), vm.state.value)
    }

    @Test fun `stop does nothing when not listening`() {
        val speech = FakeDictation()
        DictationViewModel(speech).stop()
        assertEquals(0, speech.stops)
    }

    @Test fun `after a cancel a late result cannot reach any field`() = runTest(dispatcher) {
        val speech = FakeDictation()
        val vm = DictationViewModel(speech)
        vm.text.test {
            vm.start("chat", "", "en-CA")
            val late = speech.listener!!
            vm.cancel()
            assertTrue(speech.cancels > 0)
            late.onPartial("leaked")
            late.onFinal("leaked")
            late.onFailed(DictationFailure.OTHER)
            expectNoEvents()
            assertEquals(DictationState(), vm.state.value)
        }
    }

    @Test fun `starting on another field ends the first one`() = runTest(dispatcher) {
        val speech = FakeDictation()
        val vm = DictationViewModel(speech)
        vm.text.test {
            vm.start("first", "", "en-CA")
            val first = speech.listener!!
            vm.start("second", "", "en-CA")
            first.onPartial("old")
            speech.listener!!.onPartial("new")
            assertEquals(DictatedText("second", "new"), awaitItem())
            assertEquals("second", vm.state.value.fieldId)
        }
    }

    @Test fun `a field leaving the screen ends only its own dictation`() {
        val speech = FakeDictation()
        val vm = DictationViewModel(speech)
        vm.start("chat", "", "en-CA")
        vm.cancelField("other")
        assertTrue(vm.state.value.listening)
        vm.cancelField("chat")
        assertFalse(vm.state.value.listening)
    }

    @Test fun `each failure explains itself and frees the field`() {
        val expected = mapOf(
            DictationFailure.NOTHING_HEARD to DictationMessage.NOTHING_HEARD,
            DictationFailure.LANGUAGE_UNAVAILABLE to DictationMessage.LANGUAGE_UNAVAILABLE,
            DictationFailure.PERMISSION to DictationMessage.PERMISSION_DENIED,
            DictationFailure.OTHER to DictationMessage.FAILED,
        )
        expected.forEach { (failure, message) ->
            val speech = FakeDictation()
            val vm = DictationViewModel(speech)
            vm.start("chat", "", "en-CA")
            speech.listener!!.onFailed(failure)
            assertEquals(DictationState("chat", listening = false, message = message), vm.state.value)
        }
    }

    @Test fun `a refused permission shows the reason and the next start clears it`() {
        val speech = FakeDictation()
        val vm = DictationViewModel(speech)
        vm.permissionDenied("chat")
        assertEquals(DictationMessage.PERMISSION_DENIED, vm.state.value.message)
        assertEquals(0, speech.starts)
        vm.start("chat", "", "en-CA")
        assertNull(vm.state.value.message)
    }

    @Test fun `a recognizer that throws never crashes the app`() {
        val vm = DictationViewModel(FakeDictation(onStart = { throw IllegalStateException("no service") }))
        vm.start("chat", "", "en-CA")
        assertEquals(DictationState("chat", listening = false, message = DictationMessage.FAILED), vm.state.value)
        assertFalse(DictationViewModel(FakeDictation(availability = { throw SecurityException() })).available)
    }

    @Test fun `availability comes from the recognizer`() {
        assertTrue(DictationViewModel(FakeDictation()).available)
        assertFalse(DictationViewModel(FakeDictation(availability = { false })).available)
    }
}
