package ca.weeklydeals.app.ui.logitnow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.NotePhotoInput
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.ui.text.UiText
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LogItNowUiState(
    val draft: LogItNowDraft = LogItNowDraft(),
    val isSaving: Boolean = false,
    /** Creation time of the stored note. Set only after the insert has returned (#125). */
    val savedAt: Long? = null,
    val showBlankError: Boolean = false,
    val error: UiText? = null,
)

/** Writes one note to the encrypted journal; production passes [NoteRepository.saveWithPhotos]. */
fun interface LogEntrySaver {
    suspend fun save(type: NoteType, title: String, body: String, photos: List<NotePhotoInput>): NoteEntity
}

/**
 * "Log it now" (#125): save one private line in seconds. The draft stays in memory only and is
 * dropped with the unlocked session; nothing is written until Save privately.
 */
class LogItNowViewModel(
    private val saver: LogEntrySaver,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {
    private val mutableState = MutableStateFlow(LogItNowUiState())
    val state: StateFlow<LogItNowUiState> = mutableState.asStateFlow()

    /** Any edit starts a new entry, so an earlier "Saved" message is cleared. */
    fun updateDraft(transform: (LogItNowDraft) -> LogItNowDraft) {
        if (mutableState.value.isSaving) return
        mutableState.update {
            it.copy(draft = transform(it.draft), savedAt = null, error = null, showBlankError = false)
        }
    }

    fun save(labels: LogLabels) {
        val current = mutableState.value
        if (current.isSaving) return
        if (current.draft.text.isBlank()) {
            mutableState.update { it.copy(showBlankError = true, savedAt = null) }
            return
        }
        val entry = LogEntryFormatter.format(current.draft, labels, zone())
        mutableState.update { it.copy(isSaving = true, error = null, showBlankError = false, savedAt = null) }
        viewModelScope.launch {
            try {
                val note = saver.save(entry.type, entry.title, entry.body, emptyList())
                mutableState.update { LogItNowUiState(savedAt = note.createdAt) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // The draft is kept so nothing typed is lost.
                mutableState.update { it.copy(isSaving = false, error = UiText.Resource(R.string.log_now_save_failed)) }
            }
        }
    }

    companion object {
        fun saverFor(repository: NoteRepository) = LogEntrySaver { type, title, body, photos ->
            repository.saveWithPhotos(id = null, type = type, title = title, body = body, photos = photos)
        }
    }
}
