package ca.weeklydeals.app.ui.help

import androidx.lifecycle.ViewModelStore
import ca.weeklydeals.app.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HelpChatViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { store.clear(); Dispatchers.resetMain() }

    private fun model(provider: HelpReplyProvider = LocalAppGuide()) =
        HelpChatViewModel(provider).also { store.put("help", it) }

    @Test fun `suggested topics return the correct guide even if question language changes`() = runTest {
        val vm = model()
        vm.send("A translated question", HelpTopic.NOTES)
        advanceUntilIdle()
        assertEquals(R.string.help_chat_reply_notes, vm.state.value.messages.last().textRes)
        assertTrue(vm.state.value.isLocalGuide)
        assertFalse(vm.state.value.isLoading)
    }

    @Test fun `unknown free text explains guide limits`() = runTest {
        val vm = model()
        vm.send("  Tell me a joke  ")
        advanceUntilIdle()
        assertEquals("Tell me a joke", vm.state.value.messages.first().text)
        assertEquals(R.string.help_chat_reply_fallback, vm.state.value.messages.last().textRes)
    }

    @Test fun `retry answers the failed question without duplicating it`() = runTest {
        var attempts = 0
        val vm = model { _, _ ->
            if (++attempts == 1) error("Unavailable")
            HelpAnswer(text = "A recovered reply")
        }
        vm.send("How do I pair?")
        advanceUntilIdle()
        assertTrue(vm.state.value.hasError)
        assertEquals(1, vm.state.value.messages.size)
        vm.retry()
        advanceUntilIdle()
        assertFalse(vm.state.value.hasError)
        assertEquals(2, vm.state.value.messages.size)
        assertEquals("A recovered reply", vm.state.value.messages.last().text)
    }

    @Test fun `loading prevents duplicate sends and retry requests`() = runTest {
        val answer = CompletableDeferred<HelpAnswer>()
        var attempts = 0
        val vm = model { _, _ -> attempts++; answer.await() }
        vm.send("pairing")
        runCurrent()
        vm.send("another request")
        vm.retry()
        assertTrue(vm.state.value.isLoading)
        assertEquals(1, attempts)
        answer.complete(HelpAnswer(textRes = R.string.help_chat_reply_pairing))
        advanceUntilIdle()
        assertEquals(2, vm.state.value.messages.size)
    }
}
