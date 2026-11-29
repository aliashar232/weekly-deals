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

/** Voice and photo parts of "Log it now" (#125). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LogItNowMediaTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = androidx.lifecycle.ViewModelStore()
    private var stored = 0
    private val events = mutableListOf<String>()
    private val savedBodies = mutableListOf<String>()
    private var noteFailures = 0
    private var voiceFailure = false
    private val voiceBytesSeen = mutableListOf<ByteArray>()

    private val noteSaver = LogEntrySaver { type, title, body, _ ->
        events += "note"
        if (noteFailures > 0) {
            noteFailures--
            error("disk full")
        }
        savedBodies += body
        NoteEntity(id = "entry-1", type = type, title = title, body = body, createdAt = 7_000L, updatedAt = 7_000L)
    }
    private val voiceSaver = VoiceNoteSaver { fileName, bytes ->
        events += "voice"
        voiceBytesSeen += bytes.copyOf()
        bytes.fill(0)
        if (voiceFailure) error("vault locked")
        fileName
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

    private fun viewModel(
        voice: VoiceNoteSaver? = voiceSaver,
        photos: EntryPhotoAttacher? = null,
        saver: LogEntrySaver = noteSaver,
    ) = LogItNowViewModel(saver, voice, photos, zone = { ZoneOffset.UTC }, clock = { 1_764_000_000_000L })
        .also { store.put("vm${stored++}", it) }

    private val labels = testLabels.copy(voice = "Voice note (in Documents)")

    @Test
    fun `voice note is stored before the entry and the entry names it`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.updateDraft { it.copy(text = "Recorded the shouting") }
        vm.setVoiceClip(byteArrayOf(1, 2, 3), 12_000L)

        vm.save(labels)
        advanceUntilIdle()

        assertEquals(listOf("voice", "note"), events)
        assertTrue(voiceBytesSeen.single().contentEquals(byteArrayOf(1, 2, 3)))
        assertTrue(savedBodies.single().endsWith("Voice note (in Documents): Voice note 2025-11-24 16-00.m4a"))
        assertNull(vm.state.value.voiceDurationMs)
        assertEquals(7_000L, vm.state.value.savedAt)
    }

    @Test
    fun `if the voice note cannot be stored nothing is saved and the clip is kept`() = runTest(dispatcher) {
        voiceFailure = true
        val vm = viewModel()
        vm.updateDraft { it.copy(text = "Keep both") }
        vm.setVoiceClip(byteArrayOf(4, 5), 3_000L)

        vm.save(labels)
        advanceUntilIdle()

        assertEquals(listOf("voice"), events)
        assertNull(vm.state.value.savedAt)
        assertEquals(3_000L, vm.state.value.voiceDurationMs)
        assertEquals(UiText.Resource(R.string.log_now_save_failed), vm.state.value.error)

        voiceFailure = false
        vm.save(labels)
        advanceUntilIdle()
        assertTrue("the kept clip is still intact", voiceBytesSeen.last().contentEquals(byteArrayOf(4, 5)))
        assertEquals(7_000L, vm.state.value.savedAt)
    }

    @Test
    fun `retry after a failed entry write does not store the voice note twice`() = runTest(dispatcher) {
        noteFailures = 1
        val vm = viewModel()
        vm.updateDraft { it.copy(text = "Try again") }
        vm.setVoiceClip(byteArrayOf(9), 1_000L)

        vm.save(labels)
        advanceUntilIdle()
        vm.save(labels)
        advanceUntilIdle()

        assertEquals(listOf("voice", "note", "note"), events)
        assertEquals(7_000L, vm.state.value.savedAt)
    }

    @Test
    fun `without a document vault there is no voice option`() = runTest(dispatcher) {
        val vm = viewModel(voice = null)
        assertFalse(vm.state.value.voiceAvailable)

        val bytes = byteArrayOf(1, 2)
        vm.setVoiceClip(bytes, 1_000L)

        assertNull(vm.state.value.voiceDurationMs)
        assertTrue(bytes.all { it == 0.toByte() })
    }

    @Test
    fun `removing a clip zeroes it and saves no voice line`() = runTest(dispatcher) {
        val vm = viewModel()
        val bytes = byteArrayOf(7, 7, 7)
        vm.updateDraft { it.copy(text = "Changed my mind") }
        vm.setVoiceClip(bytes, 2_000L)

        vm.removeVoiceClip()
        vm.save(labels)
        advanceUntilIdle()

        assertTrue(bytes.all { it == 0.toByte() })
        assertEquals(listOf("note"), events)
        assertEquals("Changed my mind", savedBodies.single())
    }

    @Test
    fun `photo added message appears only after the photo is stored`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Int>()
        val vm = viewModel(photos = EntryPhotoAttacher { _, _ -> gate.await() })
        var done = false

        vm.attachPhoto("entry-1", load = { NotePhotoInput("p1", NoteRepository.JPEG_MIME_TYPE, byteArrayOf(1)) }) { done = true }
        runCurrent()
        assertTrue(vm.state.value.isAttachingPhoto)
        assertNull(vm.state.value.photoAddedAt)

        gate.complete(1)
        advanceUntilIdle()
        assertEquals(1_764_000_000_000L, vm.state.value.photoAddedAt)
        assertEquals("entry-1", vm.state.value.savedEntryId)
        assertEquals(1, vm.state.value.savedEntryPhotos)
        assertTrue(done)
    }

    @Test
    fun `a photo that cannot be read shows an honest error and still finishes`() = runTest(dispatcher) {
        val vm = viewModel(photos = EntryPhotoAttacher { _, _ -> 1 })
        var done = false

        vm.attachPhoto("entry-1", load = { error("unreadable") }) { done = true }
        advanceUntilIdle()

        assertNull(vm.state.value.photoAddedAt)
        assertEquals(UiText.Resource(R.string.log_now_photo_failed), vm.state.value.photoError)
        assertTrue(done)
    }

    @Test
    fun `photos added to a saved security event keep its date and the chain intact`() = runTest(dispatcher) {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            var now = 1_000L
            val repository = NoteRepository(db.noteDao) { now++ }
            val attacher = LogItNowViewModel.photoAttacherFor(repository)
            val entry = repository.saveWithPhotos(null, NoteType.SECURITY_EVENT, "Breach", "Car outside", emptyList())

            val bytes = byteArrayOf(1, 2, 3)
            val count = attacher.attach(entry.id, NotePhotoInput("photo-a", NoteRepository.JPEG_MIME_TYPE, bytes))

            assertEquals(1, count)
            assertTrue(bytes.all { it == 0.toByte() })
            val stored = repository.get(entry.id)!!
            assertEquals(entry.createdAt, stored.createdAt)
            assertEquals("Car outside", stored.body)
            assertEquals(entry.id, repository.observePhotoMetadata().first().single().noteId)
            assertTrue(repository.verifyChain() is ChainVerification.Intact)
        } finally {
            db.close()
        }
    }

    @Test
    fun `an entry never takes more than four photos`() = runTest(dispatcher) {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            var now = 1_000L
            val repository = NoteRepository(db.noteDao) { now++ }
            val attacher = LogItNowViewModel.photoAttacherFor(repository)
            val entry = repository.create(NoteType.NOTE, "", "Bruises photographed")
            repeat(4) { attacher.attach(entry.id, NotePhotoInput("p$it", NoteRepository.JPEG_MIME_TYPE, byteArrayOf(1))) }

            val fifth = byteArrayOf(5)
            val result = runCatching { attacher.attach(entry.id, NotePhotoInput("p5", NoteRepository.JPEG_MIME_TYPE, fifth)) }

            assertTrue(result.isFailure)
            assertTrue(fifth.all { it == 0.toByte() })
            assertEquals(4, repository.observePhotoMetadata().first().size)
        } finally {
            db.close()
        }
    }
}
