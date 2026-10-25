package ca.weeklydeals.app.ui.updates

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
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
    private val error = MutableStateFlow<UiText?>(null)
    private var observation: Job? = null

    /** The paired chat currently on screen, or null. */
    private val openConversation = MutableStateFlow<String?>(null)

    /** Entries with a mark-read request still running, so one entry is not sent twice. */
    private val marking = mutableSetOf<String>()

    val state: StateFlow<UpdatesUiState> = combine(entries, labels, error) { entries, labels, error ->
        UpdatesUiState(
            items = entries.orEmpty().mapNotNull { it.toUiModel(labels) },
            isLoading = entries == null && error == null,
            errorMessage = error,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UpdatesUiState(isLoading = true))

    init {
        retry()
        // Anything unread in the open chat has been seen, so mark it read as it arrives.
        viewModelScope.launch {
            combine(entries, openConversation) { entries, open ->
                if (open == null) emptyList() else entries.orEmpty().filter { !it.read && it.conversationId == open }
            }.collect { unread -> unread.forEach { markRead(it.id) } }
        }
    }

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

    /** Marks the updates of [conversationId] read while that chat is on screen; null when none is. */
    fun setOpenConversation(conversationId: String?) {
        openConversation.value = conversationId
    }

    /** Best effort: if it fails, the entry simply stays unread. */
    fun markRead(id: String) {
        if (entries.value?.any { it.id == id && !it.read } != true) return
        if (!marking.add(id)) return
        viewModelScope.launch {
            try {
                inbox.markRead(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Offline or the entry is gone; nothing to tell the survivor.
            } finally {
                marking.remove(id)
            }
        }
    }

    private fun InboxEntry.toUiModel(labels: Map<String, String>): UpdateUiModel? {
        val name = conversationId?.let(labels::get)
        val title = when (type) {
            CoverNotificationWording.NEW_MESSAGE -> if (name == null) UiText.Resource(R.string.hidden_update_new_message_default) else UiText.Resource(R.string.hidden_update_new_message, listOf(name))
            CoverNotificationWording.ALERT_ACKNOWLEDGED -> if (name == null) UiText.Resource(R.string.hidden_update_alert_seen_default) else UiText.Resource(R.string.hidden_update_alert_seen, listOf(name))
            else -> return null
        }
        return UpdateUiModel(id, title, createdAt, read, conversationId)
    }

    private companion object {
        val LOAD_ERROR = UiText.Resource(R.string.hidden_updates_could_not_be_loaded_check_your_7672)
    }
}
