package ca.weeklydeals.app.ui.securityevents

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.local.NoteHashChain
import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.local.entity.NotePhotoMetadata
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.data.repository.NotePhotoInput
import ca.weeklydeals.app.ui.dashboard.JournalEntryDraft
import ca.weeklydeals.app.ui.dashboard.JournalEntryUiModel
import ca.weeklydeals.app.ui.dashboard.JournalPhotoPreview
import ca.weeklydeals.app.ui.dashboard.JournalPhotoSelection
import ca.weeklydeals.app.ui.dashboard.JournalPhotoUiModel
import ca.weeklydeals.app.ui.dashboard.NotesIncidentsUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Lives only for the unlocked session; records persist in the encrypted Room store. */
class SecurityEventsViewModel(
    private val noteRepository: NoteRepository,
    private val confirmCloudDeletion: (suspend (String) -> Unit)? = null,
) : ViewModel() {
    private val notes = MutableStateFlow<List<NoteEntity>>(emptyList())
    private val mutableState = MutableStateFlow(NotesIncidentsUiState(isLoading = true))
    val state = mutableState.asStateFlow()
    private var observation: Job? = null

    val securityEvents: StateFlow<List<NoteEntity>> = notes
        .map { entries ->
            entries.filter { it.type == NoteType.SECURITY_EVENT }
                .sortedByDescending(NoteEntity::createdAt)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init { retry() }

    fun retry() {
        observation?.cancel()
        observation = viewModelScope.launch {
            mutableState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                combine(noteRepository.observeAll(), noteRepository.observePhotoMetadata()) { entries, photos ->
                    entries to photos.groupBy(NotePhotoMetadata::noteId)
                }.collect { (entries, photosByNote) ->
                    notes.value = entries
                    val chainStatus = NoteHashChain.verifyChain(entries)
                    mutableState.update {
                        it.copy(
                            entries = entries.map { entry ->
                                JournalEntryUiModel(
                                    id = entry.id,
                                    type = entry.type,
                                    title = entry.title,
                                    body = entry.body,
                                    createdAt = entry.createdAt,
                                    updatedAt = entry.updatedAt,
                                    shared = entry.shared,
                                    photos = photosByNote[entry.id].orEmpty().map { photo ->
                                        JournalPhotoUiModel(photo.id, photo.mimeType, photo.createdAt)
                                    },
                                )
                            },
                            chainStatus = chainStatus,
                            isLoading = false, errorMessage = null,
                        )
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update {
                    it.copy(isLoading = false, errorMessage = UiText.Resource(R.string.hidden_could_not_load_your_entries_try_again_9649))
                }
            }
        }
    }

    fun saveEntry(
        id: String?,
        draft: JournalEntryDraft,
        photoLoader: suspend (JournalPhotoSelection) -> NotePhotoInput = {
            error("Photo loading is unavailable.")
        },
    ) {
        if (state.value.isSaving) return
        if (draft.body.isBlank()) {
            mutableState.update { it.copy(failedDeletionId = null, actionError = UiText.Resource(R.string.hidden_add_some_details_before_saving_0f3f)) }
            return
        }
        mutableState.update { it.copy(isSaving = true, actionError = null, failedDeletionId = null) }
        viewModelScope.launch {
            val photos = mutableListOf<NotePhotoInput>()
            try {
                draft.selectedPhotos.forEach { selection -> photos += photoLoader(selection) }
                noteRepository.saveWithPhotos(
                    id = id,
                    type = draft.type,
                    title = draft.title.trim(),
                    body = draft.body.trim(),
                    photos = photos,
                )
                mutableState.update {
                    it.copy(isSaving = false, savedRevision = it.savedRevision + 1)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update {
                    it.copy(isSaving = false, actionError = UiText.Resource(R.string.hidden_could_not_save_this_entry_your_draft_41e6))
                }
            } finally {
                photos.forEach { it.bytes.fill(0) }
            }
        }
    }

    fun openPhoto(id: String) {
        viewModelScope.launch {
            try {
                val photo = noteRepository.getPhoto(id) ?: error("Photo is unavailable.")
                closePhotoPreview()
                mutableState.update {
                    it.copy(photoPreview = JournalPhotoPreview(photo.id, photo.bytes))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(failedDeletionId = null, actionError = UiText.Resource(R.string.hidden_could_not_open_this_photo_eaac)) }
            }
        }
    }

    fun closePhotoPreview() {
        mutableState.value.photoPreview?.bytes?.fill(0)
        mutableState.update { it.copy(photoPreview = null) }
    }

    fun addSecurityEvent(title: String, body: String) =
        saveEntry(null, JournalEntryDraft(NoteType.SECURITY_EVENT, title, body))

    fun deleteSecurityEvent(id: String) = deleteEntry(id)

    fun deleteEntry(id: String) {
        if (state.value.isSaving) return
        mutableState.update { it.copy(isSaving = true, actionError = null, failedDeletionId = null) }
        viewModelScope.launch {
            if (confirmCloudDeletion != null) {
                val confirmed = try {
                    withTimeoutOrNull(20_000) { confirmCloudDeletion.invoke(id); true } ?: false
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    false
                }
                if (!confirmed) {
                    mutableState.update {
                        it.copy(isSaving = false, failedDeletionId = id,
                            actionError = UiText.Resource(R.string.entry_cloud_delete_failed))
                    }
                    return@launch
                }
            }
            try {
                noteRepository.delete(id)
                mutableState.update { it.copy(isSaving = false) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update {
                    it.copy(isSaving = false, actionError = UiText.Resource(R.string.hidden_could_not_delete_this_entry_try_again_4132))
                }
            }
        }
    }

    override fun onCleared() {
        closePhotoPreview()
        super.onCleared()
    }
}
