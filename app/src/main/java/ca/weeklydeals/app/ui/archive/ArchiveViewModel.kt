package ca.weeklydeals.app.ui.archive

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.local.entity.ConversationEntity
import ca.weeklydeals.app.data.local.entity.MessageEntity
import ca.weeklydeals.app.data.repository.MessageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ArchiveUiState(val conversations: List<ConversationEntity> = emptyList(), val selected: String? = null,
    val messages: List<MessageEntity> = emptyList(), val error: UiText? = null)

class ArchiveViewModel(private val repository: MessageRepository) : ViewModel() {
    private val mutable = MutableStateFlow(ArchiveUiState())
    val state = mutable.asStateFlow()
    private var reading: Job? = null
    init {
        viewModelScope.launch {
            try {
                repository.observeArchived().collect { rows ->
                    mutable.update { it.copy(conversations = rows) }
                    if (state.value.selected != null && rows.none { it.id == state.value.selected }) close()
                }
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) { mutable.update { it.copy(error = UiText.Resource(R.string.hidden_private_storage_closed_unlock_again_to_load_d489)) } }
        }
    }
    fun open(id: String) {
        if (state.value.conversations.none { it.id == id }) return
        reading?.cancel()
        mutable.update { it.copy(selected = id, messages = emptyList(), error = null) }
        reading = viewModelScope.launch {
            try { repository.observeMessages(id).collect { messages -> mutable.update { it.copy(messages = messages) } } }
            catch (error: CancellationException) { throw error }
            catch (_: Exception) { mutable.update { it.copy(error = UiText.Resource(R.string.hidden_history_could_not_be_read_unlock_again_3b37)) } }
        }
    }
    fun close() { reading?.cancel(); mutable.update { it.copy(selected = null, messages = emptyList()) } }
    fun delete(id: String) { viewModelScope.launch {
        try { repository.deleteArchived(id); close() }
        catch (error: CancellationException) { throw error }
        catch (_: Exception) { mutable.update { it.copy(error = UiText.Resource(R.string.hidden_conversation_could_not_be_deleted_try_again_0979)) } }
    } }
}
