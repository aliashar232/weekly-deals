package ca.weeklydeals.app.ui.updates

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.notifications.CoverNotificationWording
import ca.weeklydeals.app.data.notifications.InboxEntry
import ca.weeklydeals.app.data.notifications.InboxSource
import ca.weeklydeals.app.ui.dashboard.UpdateUiModel
import ca.weeklydeals.app.ui.dashboard.UpdatesUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The Updates tab of the unlocked app (#7 task 7.3). Lives only while the dashboard is open,
 * so the inbox listener runs only after unlock. Real wording, including the contact's name
 * from the encrypted local contacts, exists only here and never in a push.
 */
class UpdatesViewModel(private val inbox: InboxSource) : ViewModel() {

    /** Null until the first snapshot arrives. */
    private val entries = MutableStateFlow<List<InboxEntry>?>(null)
    private val labels = MutableStateFlow<Map<String, String>>(emptyMap())
    private val error = MutableStateFlow<String?>(null)
    private var observation: Job? = null

    val state: StateFlow<UpdatesUiState> = combine(entries, labels, error) { entries, labels, error ->
        UpdatesUiState(
            items = entries.orEmpty().mapNotNull { it.toUiModel(labels) },
            isLoading = entries == null && error == null,
            errorMessage = error,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UpdatesUiState(isLoading = true))

    init { retry() }

    fun retry() {
        observation?.cancel()
        error.value = null
        observation = viewModelScope.launch {
            try {
                inbox.observe().collect { entries.value = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error.value = LOAD_ERROR
            }
        }
    }

    /** Conversation ID to the contact's local display name, from the paired chat threads. */
    fun setThreadLabels(threadLabels: Map<String, String>) {
        labels.value = threadLabels
    }

    /** Best effort: if it fails, the entry simply stays unread. */
    fun markRead(id: String) {
        if (entries.value?.any { it.id == id && !it.read } != true) return
        viewModelScope.launch {
            try {
                inbox.markRead(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Offline or the entry is gone; nothing to tell the survivor.
            }
        }
    }

    private fun InboxEntry.toUiModel(labels: Map<String, String>): UpdateUiModel? {
        val name = conversationId?.let(labels::get)
        val title = when (type) {
            CoverNotificationWording.NEW_MESSAGE -> "New message from ${name ?: "a trusted contact"}"
            CoverNotificationWording.ALERT_ACKNOWLEDGED -> "${name ?: "A trusted contact"} saw your alert"
            else -> return null
        }
        return UpdateUiModel(id, title, createdAt, read, conversationId)
    }

    private companion object {
        const val LOAD_ERROR = "Updates could not be loaded. Check your connection and try again."
    }
}
