package ca.weeklydeals.app.ui.securityevents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.repository.NoteRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SecurityEventsViewModel(
    private val noteRepository: NoteRepository,
) : ViewModel() {

    val securityEvents: StateFlow<List<NoteEntity>> =
        noteRepository.observeAll()
            .map { notes ->
                notes.filter { it.type == NoteType.SECURITY_EVENT }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    fun addSecurityEvent(
        title: String,
        body: String,
    ) {
        viewModelScope.launch {
            noteRepository.create(
                type = NoteType.SECURITY_EVENT,
                title = title,
                body = body,
            )
        }
    }

    fun deleteSecurityEvent(id: String) {
        viewModelScope.launch {
            noteRepository.delete(id)
        }
    }
}
