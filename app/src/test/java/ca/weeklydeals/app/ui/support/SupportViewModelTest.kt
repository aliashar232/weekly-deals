package ca.weeklydeals.app.ui.support

import androidx.lifecycle.ViewModelStore
import ca.weeklydeals.app.data.local.entity.ConversationEntity
import ca.weeklydeals.app.data.local.entity.ConversationKind
import ca.weeklydeals.app.data.local.entity.DeliveryStatus
import ca.weeklydeals.app.data.local.entity.MessageEntity
import ca.weeklydeals.app.data.repository.MessageRepository
import ca.weeklydeals.app.data.support.ListenerHandle
import ca.weeklydeals.app.data.support.SupportCaseSummary
import ca.weeklydeals.app.data.support.SupportGateway
import ca.weeklydeals.app.data.support.SupportMessage
import ca.weeklydeals.app.data.support.SupportSendResult
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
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
class SupportViewModelTest {

    private data class SentCall(
        val caseId: String?,
        val clientMessageId: String,
        val text: String,
        val anonymous: Boolean,
        val displayName: String?,
    )

    private class FakeSupportGateway : SupportGateway {
        val sent = mutableListOf<SentCall>()
        var failSend = false
        val listening = mutableListOf<String>()
        var onUpdate: ((SupportCaseSummary?, List<SupportMessage>) -> Unit)? = null
        var removed = 0

        override suspend fun send(
            caseId: String?,
            clientMessageId: String,
            text: String,
            anonymous: Boolean,
            displayName: String?,
        ): SupportSendResult {
            sent += SentCall(caseId, clientMessageId, text, anonymous, displayName)
            if (failSend) throw IOException("offline")
            return SupportSendResult(caseId ?: CASE_ID, CASE_NUMBER)
        }

        override fun listenCase(
            caseId: String,
            onUpdate: (SupportCaseSummary?, List<SupportMessage>) -> Unit,
            onError: (Throwable) -> Unit,
        ): ListenerHandle {
            listening += caseId
            this.onUpdate = onUpdate
            return ListenerHandle { removed++ }
        }
    }

    private val gateway = FakeSupportGateway()
    private val store = ViewModelStore()

    /** The in-memory contents of the local support thread, as the encrypted database would hold them. */
    private val stored = MutableStateFlow<List<MessageEntity>>(emptyList())
    private var supportConversation = ConversationEntity(id = THREAD, kind = ConversationKind.ANONYMOUS_SUPPORT)
    private lateinit var messages: MessageRepository

    private fun setStatus(id: String, status: DeliveryStatus) {
        stored.update { list -> list.map { if (it.id == id) it.copy(status = status) else it } }
    }

    private fun viewModel(): SupportViewModel = SupportViewModel(gateway, messages).also { store.put(it.toString(), it) }

    private fun storedStatus(id: String): DeliveryStatus = stored.value.single { it.id == id }.status

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        var nextLocalId = 0
        messages = mockk()
        coEvery { messages.supportThread() } answers { supportConversation }
        every { messages.observeMessages(THREAD) } returns stored
        coEvery { messages.send(THREAD, any(), any()) } answers {
            MessageEntity(
                id = "local-${++nextLocalId}",
                conversationId = THREAD,
                outgoing = true,
                body = secondArg<String>().trim(),
                sentAt = 1_000L,
                status = DeliveryStatus.PENDING,
            ).also { message -> stored.update { it + message } }
        }
        coEvery { messages.markSent(any()) } answers { setStatus(firstArg(), DeliveryStatus.SENT) }
        coEvery { messages.markFailed(any()) } answers { setStatus(firstArg(), DeliveryStatus.FAILED) }
        coEvery { messages.linkRemote(any(), any()) } just Runs
        coEvery { messages.receiveRemote(any(), any(), any(), any(), any()) } answers {
            val message = MessageEntity(
                id = secondArg(),
                conversationId = firstArg(),
                outgoing = arg(4),
                body = thirdArg(),
                sentAt = arg(3),
                status = DeliveryStatus.SENT,
            )
            stored.update { list -> list.filterNot { it.id == message.id } + message }
            true
        }
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `anonymity is on by default and nothing listens before a case exists`() = runTest {
        val support = viewModel()

        assertTrue(support.state.value.anonymous)
        assertFalse(support.state.value.isLoading)
        assertNull(support.state.value.caseNumber)
        assertTrue(gateway.listening.isEmpty())
    }

    @Test
    fun `a named send is refused while the name is blank`() = runTest {
        val support = viewModel()
        support.setAnonymous(false)
        support.setDisplayName("   ")

        support.send("Hello")

        assertNotNull(support.state.value.errorMessage)
        assertTrue(gateway.sent.isEmpty())
        coVerify(exactly = 0) { messages.send(any(), any(), any()) }
    }

    @Test
    fun `the first send opens a case, links its id and listens to it`() = runTest {
        val support = viewModel()

        support.send("  I need help  ")

        assertEquals(listOf(SentCall(null, "local-1", "I need help", true, null)), gateway.sent)
        coVerify(exactly = 1) { messages.linkRemote(THREAD, CASE_ID) }
        assertEquals(DeliveryStatus.SENT, storedStatus("local-1"))
        assertEquals(CASE_NUMBER, support.state.value.caseNumber)
        assertEquals(listOf(CASE_ID), gateway.listening)
        assertFalse(support.state.value.isSending)
        assertNull(support.state.value.errorMessage)

        support.send("Still here")

        assertEquals(CASE_ID, gateway.sent.last().caseId)
        assertEquals("local-2", gateway.sent.last().clientMessageId)
        coVerify(exactly = 1) { messages.linkRemote(any(), any()) }
        assertEquals(listOf(CASE_ID), gateway.listening)
    }

    @Test
    fun `a named send carries the trimmed name`() = runTest {
        val support = viewModel()
        support.setAnonymous(false)
        support.setDisplayName("  Sam ")

        support.send("Hello")

        assertEquals(SentCall(null, "local-1", "Hello", false, "Sam"), gateway.sent.single())
    }

    @Test
    fun `a failed send stays on the device marked failed`() = runTest {
        gateway.failSend = true
        val support = viewModel()

        support.send("Hello")

        assertEquals(DeliveryStatus.FAILED, storedStatus("local-1"))
        assertEquals(DeliveryStatus.FAILED, support.state.value.messages.single().status)
        assertNotNull(support.state.value.errorMessage)
        assertFalse(support.state.value.isSending)
        coVerify(exactly = 0) { messages.linkRemote(any(), any()) }
        assertTrue(gateway.listening.isEmpty())
    }

    @Test
    fun `staff messages from the listener appear as incoming`() = runTest {
        supportConversation = supportConversation.copy(remoteId = CASE_ID)
        val support = viewModel()
        assertEquals(listOf(CASE_ID), gateway.listening)

        gateway.onUpdate!!(
            SupportCaseSummary(CASE_ID, CASE_NUMBER, "open", null, 3_000L),
            listOf(
                SupportMessage("local-0", "I need help", fromStaff = false, sentAt = 1_000L),
                SupportMessage("staff-1", "We are here for you", fromStaff = true, sentAt = 2_000L),
            ),
        )

        val shown = support.state.value.messages.associateBy { it.id }
        assertFalse(shown.getValue("staff-1").outgoing)
        assertEquals("We are here for you", shown.getValue("staff-1").body)
        assertTrue(shown.getValue("local-0").outgoing)
        assertEquals(CASE_NUMBER, support.state.value.caseNumber)
    }

    @Test
    fun `clearing the view model removes the listener`() = runTest {
        supportConversation = supportConversation.copy(remoteId = CASE_ID)
        viewModel()

        store.clear()

        assertEquals(1, gateway.removed)
    }

    @Test
    fun `a database closed by Quick Exit while reading messages shows an error instead of crashing`() = runTest {
        // Room's flow fails like this when lock() closes the database mid-read.
        every { messages.observeMessages(THREAD) } returns flow { throw IllegalStateException("Database is closed") }

        val support = viewModel()

        assertFalse(support.state.value.isLoading)
        assertNotNull(support.state.value.errorMessage)
    }

    private companion object {
        const val THREAD = "local-thread"
        const val CASE_ID = "case-1"
        const val CASE_NUMBER = "CASE-7KQ2MX"
    }
}
