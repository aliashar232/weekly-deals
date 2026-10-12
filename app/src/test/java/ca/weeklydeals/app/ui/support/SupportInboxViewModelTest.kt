package ca.weeklydeals.app.ui.support

import androidx.lifecycle.ViewModelStore
import ca.weeklydeals.app.data.support.ListenerHandle
import ca.weeklydeals.app.data.support.SupportCaseSummary
import ca.weeklydeals.app.data.support.SupportMessage
import ca.weeklydeals.app.data.support.SupportStaffGateway
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SupportInboxViewModelTest {

    private data class Reply(val caseId: String, val clientMessageId: String, val text: String)

    private class FakeStaffGateway : SupportStaffGateway {
        var onCases: ((List<SupportCaseSummary>) -> Unit)? = null
        val onCase = mutableMapOf<String, (SupportCaseSummary?, List<SupportMessage>) -> Unit>()
        val removed = mutableListOf<String>()
        val replies = mutableListOf<Reply>()
        var failReply = false

        override fun listenCases(
            onUpdate: (List<SupportCaseSummary>) -> Unit,
            onError: (Throwable) -> Unit,
        ): ListenerHandle {
            onCases = onUpdate
            return ListenerHandle { removed += CASES }
        }

        override fun listenCase(
            caseId: String,
            onUpdate: (SupportCaseSummary?, List<SupportMessage>) -> Unit,
            onError: (Throwable) -> Unit,
        ): ListenerHandle {
            onCase[caseId] = onUpdate
            return ListenerHandle { removed += caseId }
        }

        override suspend fun reply(caseId: String, clientMessageId: String, text: String) {
            if (failReply) throw IOException("offline")
            replies += Reply(caseId, clientMessageId, text)
        }
    }

    private val gateway = FakeStaffGateway()
    private val store = ViewModelStore()
    private var nextId = 0

    private fun viewModel(): SupportInboxViewModel =
        SupportInboxViewModel(gateway) { "reply-${++nextId}" }.also { store.put(it.toString(), it) }

    private fun case(id: String, name: String? = null) = SupportCaseSummary(id, "CASE-$id", "open", name, 1_000L)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `cases load from the live listener`() = runTest {
        val inbox = viewModel()
        assertTrue(inbox.state.value.isLoading)

        gateway.onCases!!(listOf(case("A"), case("B", name = "Sam")))

        assertFalse(inbox.state.value.isLoading)
        assertEquals(listOf("A", "B"), inbox.state.value.cases.map { it.caseId })
    }

    @Test
    fun `selecting a case shows its thread with staff replies as outgoing`() = runTest {
        val inbox = viewModel()
        gateway.onCases!!(listOf(case("A")))

        inbox.select("A")
        assertEquals("A", inbox.state.value.selectedCaseId)
        assertEquals("CASE-A", inbox.state.value.selectedCase?.caseNumber)
        gateway.onCase.getValue("A")(
            case("A"),
            listOf(
                SupportMessage("m1", "I need help", fromStaff = false, sentAt = 1_000L),
                SupportMessage("m2", "We are here", fromStaff = true, sentAt = 2_000L),
            ),
        )

        assertEquals(listOf(false, true), inbox.state.value.messages.map { it.outgoing })
        assertFalse(inbox.state.value.isLoadingThread)
    }

    @Test
    fun `a reply goes to the selected case with a fresh client id each time`() = runTest {
        val inbox = viewModel()
        inbox.select("B")

        inbox.reply("  Are you safe?  ")
        inbox.reply("We can call you back.")

        assertEquals(
            listOf(Reply("B", "reply-1", "Are you safe?"), Reply("B", "reply-2", "We can call you back.")),
            gateway.replies,
        )
        assertFalse(inbox.state.value.isSending)
    }

    @Test
    fun `nothing is sent without an open case`() = runTest {
        val inbox = viewModel()

        inbox.reply("Hello")

        assertTrue(gateway.replies.isEmpty())
    }

    @Test
    fun `a failed reply shows an error`() = runTest {
        gateway.failReply = true
        val inbox = viewModel()
        inbox.select("A")

        inbox.reply("Hello")

        assertNotNull(inbox.state.value.errorMessage)
        assertFalse(inbox.state.value.isSending)
    }

    @Test
    fun `switching cases stops the old listener and ignores its late snapshots`() = runTest {
        val inbox = viewModel()
        inbox.select("A")
        inbox.select("B")

        assertEquals(listOf("A"), gateway.removed)
        gateway.onCase.getValue("A")(case("A"), listOf(SupportMessage("old", "Old", false, 1_000L)))
        assertTrue(inbox.state.value.messages.isEmpty())

        inbox.closeCase()
        assertNull(inbox.state.value.selectedCaseId)
        assertEquals(listOf("A", "B"), gateway.removed)
    }

    @Test
    fun `clearing the view model removes every listener`() = runTest {
        val inbox = viewModel()
        inbox.select("A")

        store.clear()

        assertEquals(setOf(CASES, "A"), gateway.removed.toSet())
    }

    private companion object {
        const val CASES = "cases"
    }
}
