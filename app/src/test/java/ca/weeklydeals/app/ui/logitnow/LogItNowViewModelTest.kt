package ca.weeklydeals.app.ui.logitnow

import androidx.room.Room
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.local.ChainVerification
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.NotePhotoInput
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.ui.text.UiText
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LogItNowViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = androidx.lifecycle.ViewModelStore()
    private var stored = 0

    private class Call(val type: NoteType, val title: String, val body: String)

    /** A saver that waits until the test lets the "database write" finish. */
    private class GatedSaver : LogEntrySaver {
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<Call>()
        var failure: Exception? = null

        override suspend fun save(type: NoteType, title: String, body: String, photos: List<NotePhotoInput>): NoteEntity {
            calls += Call(type, title, body)
            gate.await()
            failure?.let { throw it }
            return NoteEntity(id = "n1", type = type, title = title, body = body, createdAt = 4_242L, updatedAt = 4_242L)
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun viewModel(saver: LogEntrySaver) =
        LogItNowViewModel(saver, zone = { ZoneOffset.UTC }).also { store.put("vm${stored++}", it) }

    @Test
    fun `saved message appears only after the write returns`() = runTest(dispatcher) {
        val saver = GatedSaver()
        val vm = viewModel(saver)
        vm.updateDraft { it.copy(text = "Followed me to the bus") }

        vm.save(testLabels)
        runCurrent()
        assertTrue(vm.state.value.isSaving)
        assertNull(vm.state.value.savedAt)

        saver.gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(4_242L, vm.state.value.savedAt)
        assertFalse(vm.state.value.isSaving)
    }

    @Test
    fun `a successful save clears the draft`() = runTest(dispatcher) {
        val saver = GatedSaver().apply { gate.complete(Unit) }
        val vm = viewModel(saver)
        vm.updateDraft { it.copy(text = "Texts all night", chips = setOf(LogChip.FOLLOWED), where = "Home") }

        vm.save(testLabels)
        advanceUntilIdle()

        assertEquals(LogItNowDraft(), vm.state.value.draft)
        assertEquals(NoteType.SECURITY_EVENT, saver.calls.single().type)
    }

    @Test
    fun `a failed write never shows saved and keeps the words`() = runTest(dispatcher) {
        val saver = GatedSaver().apply {
            failure = IllegalStateException("disk full")
            gate.complete(Unit)
        }
        val vm = viewModel(saver)
        vm.updateDraft { it.copy(text = "Keep me") }

        vm.save(testLabels)
        advanceUntilIdle()

        assertNull(vm.state.value.savedAt)
        assertEquals("Keep me", vm.state.value.draft.text)
        assertEquals(UiText.Resource(R.string.log_now_save_failed), vm.state.value.error)
        assertFalse(vm.state.value.isSaving)
    }

    @Test
    fun `blank text is not saved`() = runTest(dispatcher) {
        val saver = GatedSaver()
        val vm = viewModel(saver)
        vm.updateDraft { it.copy(text = "   ", where = "Park") }

        vm.save(testLabels)
        advanceUntilIdle()

        assertTrue(vm.state.value.showBlankError)
        assertTrue(saver.calls.isEmpty())
    }

    @Test
    fun `a second tap while saving writes only once`() = runTest(dispatcher) {
        val saver = GatedSaver()
        val vm = viewModel(saver)
        vm.updateDraft { it.copy(text = "Once") }

        vm.save(testLabels)
        runCurrent()
        vm.save(testLabels)
        saver.gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, saver.calls.size)
    }

    @Test
    fun `typing again clears the saved message`() = runTest(dispatcher) {
        val vm = viewModel(GatedSaver().apply { gate.complete(Unit) })
        vm.updateDraft { it.copy(text = "First") }
        vm.save(testLabels)
        advanceUntilIdle()

        vm.updateDraft { it.copy(text = "S") }

        assertNull(vm.state.value.savedAt)
    }

    @Test
    fun `entries saved through the real repository keep the hash chain intact`() = runTest(dispatcher) {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            var now = 1_000L
            val repository = NoteRepository(db.noteDao) { now++ }
            val vm = viewModel(LogItNowViewModel.saverFor(repository))

            vm.updateDraft { it.copy(text = "One line") }
            vm.save(testLabels)
            // Room writes on its own executor, so wait for the state rather than the test scheduler.
            vm.state.first { it.savedAt != null }
            vm.updateDraft {
                it.copy(
                    text = "Possible breach at work",
                    chips = setOf(LogChip.ORDER_BREACH),
                    answers = mapOf(LogPrompt.BREACH_CONDITION to "Stay 100 m away"),
                    whenChoice = WhenChoice.NOW,
                )
            }
            vm.save(testLabels)
            // Room writes on its own executor, so wait for the state rather than the test scheduler.
            vm.state.first { it.savedAt != null }

            val entries = repository.observeAll().first()
            assertEquals(2, entries.size)
            assertTrue(entries.any { it.type == NoteType.SECURITY_EVENT && it.body.contains("Condition? Stay 100 m away") })
            val chain = repository.verifyChain()
            assertTrue(chain is ChainVerification.Intact && chain.verifiedCount == 2)
        } finally {
            db.close()
        }
    }
}
