package ca.weeklydeals.app.ui.logitnow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.local.entity.DocCategory
import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.DocumentRepository
import ca.weeklydeals.app.data.repository.NotePhotoInput
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.ui.text.UiText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LogItNowUiState(
    val draft: LogItNowDraft = LogItNowDraft(),
    val isSaving: Boolean = false,
    /** Creation time of the stored note. Set only after the insert has returned (#125). */
    val savedAt: Long? = null,
    /** The entry just saved, so a photo can be added to it (camera or picker, after save). */
    val savedEntryId: String? = null,
    val savedEntryPhotos: Int = 0,
    val showBlankError: Boolean = false,
    val error: UiText? = null,
    /** Length of the recorded clip waiting to be saved with the entry; null when there is none. */
    val voiceDurationMs: Long? = null,
    val voiceAvailable: Boolean = false,
    /** The recording notice was accepted during this unlocked session. */
    val recordingNoticeAccepted: Boolean = false,
    val photosAvailable: Boolean = false,
    val isAttachingPhoto: Boolean = false,
    /** Set only after the photo is stored with the entry. */
    val photoAddedAt: Long? = null,
    val photoError: UiText? = null,
)

/** Writes one note to the encrypted journal; production passes [NoteRepository.saveWithPhotos]. */
fun interface LogEntrySaver {
    suspend fun save(type: NoteType, title: String, body: String, photos: List<NotePhotoInput>): NoteEntity
}

/** Stores a voice clip in the encrypted Documents vault and returns its file name. Must zero [bytes]. */
fun interface VoiceNoteSaver {
    suspend fun save(fileName: String, bytes: ByteArray): String
}

/** Adds one photo to a saved entry and returns how many photos the entry now has. */
fun interface EntryPhotoAttacher {
    suspend fun attach(noteId: String, photo: NotePhotoInput): Int
}

/**
 * "Log it now" (#125): save one private line in seconds. The draft and any voice clip stay in
 * memory only and are dropped with the unlocked session; nothing is written until Save privately.
 */
class LogItNowViewModel(
    private val saver: LogEntrySaver,
    private val voiceSaver: VoiceNoteSaver? = null,
    private val photoAttacher: EntryPhotoAttacher? = null,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        LogItNowUiState(voiceAvailable = voiceSaver != null, photosAvailable = photoAttacher != null),
    )
    val state: StateFlow<LogItNowUiState> = mutableState.asStateFlow()

    private var clip: ByteArray? = null

    /** Name of a clip already stored in Documents by a save whose note write then failed. */
    private var storedVoiceName: String? = null

    /** Any edit starts a new entry, so earlier "Saved" and photo messages are cleared. */
    fun updateDraft(transform: (LogItNowDraft) -> LogItNowDraft) {
        if (mutableState.value.isSaving) return
        mutableState.update { it.copy(draft = transform(it.draft), error = null, showBlankError = false).clearedSavedEntry() }
    }

    fun acceptRecordingNotice() = mutableState.update { it.copy(recordingNoticeAccepted = true) }

    /** Keeps [bytes] (owned from now on) to save with the entry, replacing any earlier clip. */
    fun setVoiceClip(bytes: ByteArray, durationMs: Long) {
        if (voiceSaver == null || mutableState.value.isSaving) {
            bytes.fill(0)
            return
        }
        dropClip()
        clip = bytes
        mutableState.update { it.copy(voiceDurationMs = durationMs, error = null).clearedSavedEntry() }
    }

    fun removeVoiceClip() {
        if (mutableState.value.isSaving) return
        dropClip()
        mutableState.update { it.copy(voiceDurationMs = null) }
    }

    fun save(labels: LogLabels) {
        val current = mutableState.value
        if (current.isSaving) return
        if (current.draft.text.isBlank()) {
            mutableState.update { it.copy(showBlankError = true).clearedSavedEntry() }
            return
        }
        mutableState.update { it.copy(isSaving = true, error = null, showBlankError = false).clearedSavedEntry() }
        viewModelScope.launch {
            try {
                // The voice note is stored first, so the entry never names a file that does not exist.
                val voiceName = clip?.let { bytes ->
                    storedVoiceName ?: checkNotNull(voiceSaver).save(voiceFileName(), bytes.copyOf()).also { storedVoiceName = it }
                }
                val entry = LogEntryFormatter.format(current.draft, labels, zone(), voiceName)
                val note = saver.save(entry.type, entry.title, entry.body, emptyList())
                dropClip()
                mutableState.update {
                    LogItNowUiState(
                        savedAt = note.createdAt,
                        savedEntryId = note.id,
                        voiceAvailable = it.voiceAvailable,
                        photosAvailable = it.photosAvailable,
                        recordingNoticeAccepted = it.recordingNoticeAccepted,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // The draft and clip are kept so nothing is lost.
                mutableState.update { it.copy(isSaving = false, error = UiText.Resource(R.string.log_now_save_failed)) }
            }
        }
    }

    /**
     * Adds a photo to a saved entry. [load] reads and compresses it; the photo bytes are zeroed by
     * the repository. Used right away (picker) or after the next unlock (camera).
     */
    fun attachPhoto(noteId: String, load: suspend () -> NotePhotoInput, onDone: () -> Unit = {}) {
        val attacher = photoAttacher ?: return onDone()
        if (mutableState.value.isAttachingPhoto) return
        mutableState.update {
            it.copy(isAttachingPhoto = true, photoError = null, photoAddedAt = null, savedEntryId = noteId)
        }
        viewModelScope.launch {
            try {
                val count = attacher.attach(noteId, load())
                mutableState.update {
                    it.copy(isAttachingPhoto = false, savedEntryId = noteId, savedEntryPhotos = count, photoAddedAt = clock())
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(isAttachingPhoto = false, photoError = UiText.Resource(R.string.log_now_photo_failed)) }
            } finally {
                onDone()
            }
        }
    }

    /** Shows why no photo was added (e.g. camera permission refused). The entry itself is unchanged. */
    fun reportPhotoProblem(messageRes: Int) =
        mutableState.update { it.copy(photoError = UiText.Resource(messageRes), photoAddedAt = null) }

    private fun LogItNowUiState.clearedSavedEntry() =
        copy(savedAt = null, savedEntryId = null, savedEntryPhotos = 0, photoAddedAt = null, photoError = null)

    private fun dropClip() {
        clip?.fill(0)
        clip = null
        storedVoiceName = null
    }

    private fun voiceFileName(): String =
        "Voice note " + DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm", Locale.US).format(Instant.ofEpochMilli(clock()).atZone(zone())) + ".m4a"

    override fun onCleared() {
        dropClip()
    }

    companion object {
        fun saverFor(repository: NoteRepository) = LogEntrySaver { type, title, body, photos ->
            repository.saveWithPhotos(id = null, type = type, title = title, body = body, photos = photos)
        }

        fun voiceSaverFor(documents: DocumentRepository) = VoiceNoteSaver { fileName, bytes ->
            documents.add(fileName, "audio/mp4", bytes, DocCategory.OTHER).fileName
        }

        /** Keeps the entry's type, title and body; its creation time and original hash never change. */
        fun photoAttacherFor(repository: NoteRepository) = EntryPhotoAttacher { noteId, photo ->
            try {
                val note = checkNotNull(repository.get(noteId)) { "Entry no longer exists." }
                val existing = repository.observePhotoMetadata().first().count { it.noteId == noteId }
                require(existing < NoteRepository.MAX_PHOTOS_PER_NOTE) { "This entry already has the most photos." }
                repository.saveWithPhotos(noteId, note.type, note.title, note.body, listOf(photo))
                existing + 1
            } finally {
                photo.bytes.fill(0)
            }
        }
    }
}
