package ca.weeklydeals.app.ui.updates

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import app.cash.turbine.test
import ca.weeklydeals.app.data.notifications.InboxEntry
import ca.weeklydeals.app.data.notifications.InboxSource
import ca.weeklydeals.app.ui.dashboard.UpdateUiModel
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class UpdatesViewModelTest {

    private class FakeInbox : InboxSource {
        val entries = MutableSharedFlow<List<InboxEntry>>(replay = 1)
        var failNext = false
        var failMarkRead = false
        val markedRead = mutableListOf<String>()

        override fun observe(): Flow<List<InboxEntry>> = flow {
            if (failNext) {
                failNext = false
                throw IOException("offline")
            }
            entries.collect { emit(it) }
        }

        override suspend fun markRead(id: String) {
            if (failMarkRead) throw IOException("offline")
            markedRead += id
        }
    }

    private val inbox = FakeInbox()
    private val store = androidx.lifecycle.ViewModelStore()

    private fun entry(id: String, type: String = "new_message", conversation: String? = "conv-1", read: Boolean = false) =
        InboxEntry(id = id, type = type, conversationId = conversation, createdAt = 1_000L, read = read)

    private fun viewModel(): UpdatesViewModel = UpdatesViewModel(inbox).also { store.put(it.toString(), it) }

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
    fun `starts loading until the inbox answers`() = runTest {
        val updates = viewModel()

        assertTrue(updates.state.value.isLoading)
        inbox.entries.emit(emptyList())
        assertFalse(updates.state.value.isLoading)
        assertTrue(updates.state.value.items.isEmpty())
    }

    @Test
    fun `a new message names the contact from the local thread labels`() = runTest {
        val updates = viewModel()
        updates.setThreadLabels(mapOf("conv-1" to "Alex Sample"))
        inbox.entries.emit(listOf(entry("e-1")))

        assertEquals(
            listOf(UpdateUiModel("e-1", UiText.Resource(R.string.hidden_update_new_message, listOf("Alex Sample")), 1_000L, read = false, conversationId = "conv-1")),
            updates.state.value.items,
        )
        assertEquals(1, updates.state.value.unreadCount)
    }

    @Test
    fun `an unknown conversation falls back to a neutral name`() = runTest {
        val updates = viewModel()
        inbox.entries.emit(listOf(entry("e-1", conversation = "conv-9")))

        assertEquals(UiText.Resource(R.string.hidden_update_new_message_default), updates.state.value.items.single().title)
    }

    @Test
    fun `labels that arrive later update the wording`() = runTest {
        val updates = viewModel()
        updates.state.test {
            inbox.entries.emit(listOf(entry("e-1")))
            assertEquals(UiText.Resource(R.string.hidden_update_new_message_default), expectMostRecentItem().items.single().title)

            updates.setThreadLabels(mapOf("conv-1" to "Jordan Example"))
            assertEquals(UiText.Resource(R.string.hidden_update_new_message, listOf("Jordan Example")), awaitItem().items.single().title)
        }
    }

    @Test
    fun `an acknowledged alert is shown, unknown types are skipped`() = runTest {
        val updates = viewModel()
        updates.setThreadLabels(mapOf("conv-1" to "Alex Sample"))
        inbox.entries.emit(
            listOf(
                entry("e-1", type = "alert_acknowledged"),
                entry("e-2", type = "from_a_newer_version"),
            ),
        )

        assertEquals(listOf(UiText.Resource(R.string.hidden_update_alert_seen, listOf("Alex Sample"))), updates.state.value.items.map(UpdateUiModel::title))
    }

    @Test
    fun `read entries do not count as unread`() = runTest {
        val updates = viewModel()
        inbox.entries.emit(listOf(entry("e-1", read = true), entry("e-2"), entry("e-3")))

        assertEquals(2, updates.state.value.unreadCount)
    }

    @Test
    fun `marking an unread entry read reaches the inbox`() = runTest {
        val updates = viewModel()
        inbox.entries.emit(listOf(entry("e-1"), entry("e-2", read = true)))

        updates.markRead("e-1")
        updates.markRead("e-2")
        updates.markRead("missing")

        assertEquals(listOf("e-1"), inbox.markedRead)
    }

    @Test
    fun `opening a chat marks only that chat's unread updates read`() = runTest {
        val updates = viewModel()
        inbox.entries.emit(
            listOf(
                entry("e-1", conversation = "conv-1"),
                entry("e-2", conversation = "conv-1", read = true),
                entry("e-3", conversation = "conv-2"),
            ),
        )

        updates.setOpenConversation("conv-1")

        assertEquals(listOf("e-1"), inbox.markedRead)
    }

    @Test
    fun `a message arriving while its chat is open is marked read`() = runTest {
        val updates = viewModel()
        inbox.entries.emit(emptyList())
        updates.setOpenConversation("conv-1")

        inbox.entries.emit(listOf(entry("e-1", conversation = "conv-1")))

        assertEquals(listOf("e-1"), inbox.markedRead)
    }

    @Test
    fun `nothing is marked read once the chat is closed`() = runTest {
        val updates = viewModel()
        inbox.entries.emit(emptyList())
        updates.setOpenConversation("conv-1")
        updates.setOpenConversation(null)

        inbox.entries.emit(listOf(entry("e-1", conversation = "conv-1")))

        assertTrue(inbox.markedRead.isEmpty())
    }

    @Test
    fun `nothing is marked read while no chat is open`() = runTest {
        viewModel()
        inbox.entries.emit(listOf(entry("e-1", conversation = "conv-1")))

        assertTrue(inbox.markedRead.isEmpty())
    }

    @Test
    fun `a failed mark-read is ignored`() = runTest {
        val updates = viewModel()
        inbox.failMarkRead = true
        inbox.entries.emit(listOf(entry("e-1")))

        updates.markRead("e-1")

        assertNull(updates.state.value.errorMessage)
    }

    @Test
    fun `a load failure shows an error and retry recovers`() = runTest {
        inbox.failNext = true
        val updates = viewModel()

        assertFalse(updates.state.value.isLoading)
        assertEquals(UiText.Resource(R.string.hidden_updates_could_not_be_loaded_check_your_7672), updates.state.value.errorMessage)

        inbox.entries.emit(listOf(entry("e-1")))
        updates.retry()

        assertNull(updates.state.value.errorMessage)
        assertEquals(1, updates.state.value.items.size)
    }
}
