package ca.weeklydeals.app.ui.support

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.local.entity.ConversationEntity
import ca.weeklydeals.app.data.local.entity.MessageEntity
import ca.weeklydeals.app.data.repository.MessageRepository
import ca.weeklydeals.app.data.support.ListenerHandle
import ca.weeklydeals.app.data.support.SupportGateway
import ca.weeklydeals.app.data.support.SupportMessage
import ca.weeklydeals.app.ui.dashboard.ChatMessageUiModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the survivor's support tab shows. [anonymous] is on by default (#34): staff then see only
 * [caseNumber]. [displayName] is the survivor's typed draft; it is sent only while [anonymous] is off.
 */
data class SupportUiState(
    val messages: List<ChatMessageUiModel> = emptyList(),
    val anonymous: Boolean = true,
    val displayName: String = "",
    val caseNumber: String? = null,
    val isLoading: Boolean = true,
    val isSending: Boolean = false,
    val errorMessage: UiText? = null,
)

/**
 * Anonymous support for the survivor (#34, design doc 3.2.5.c and 3.3.6).
 *
 * Every message is stored first in the encrypted local thread (SQLCipher) and only then sent to
 * the server, so nothing typed is lost offline. The local message id is the server's
 * `clientMessageId`, so a listener replay of the survivor's own message updates the same row.
 * Message text, names and case ids are never logged.
 */
class SupportViewModel(
    private val gateway: SupportGateway,
    private val messages: MessageRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(SupportUiState())
    val state: StateFlow<SupportUiState> = mutableState.asStateFlow()

    /** The local ANONYMOUS_SUPPORT thread; null until it has been opened. */
    private var thread: ConversationEntity? = null

    /** The server case id of [thread]; null until the first message opens a case. */
    private var caseId: String? = null
    private var listener: ListenerHandle? = null
    private var listenedCaseId: String? = null

    init {
        viewModelScope.launch {
            val opened = try {
                messages.supportThread()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(isLoading = false, errorMessage = OPEN_ERROR) }
                return@launch
            }
            thread = opened
            caseId = opened.remoteId
            opened.remoteId?.let { listen(it) }
            try {
                messages.observeMessages(opened.id).collect { stored ->
                    mutableState.update { state ->
                        state.copy(messages = stored.map { it.toUiModel() }, isLoading = false)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Quick Exit closes the database while this may still be reading it ("Database is
                // closed"); uncaught, that crashed the app. Show the usual message instead.
                mutableState.update { it.copy(isLoading = false, errorMessage = OPEN_ERROR) }
            }
        }
    }

    fun setAnonymous(anonymous: Boolean) {
        mutableState.update { it.copy(anonymous = anonymous, errorMessage = null) }
    }

    fun setDisplayName(name: String) {
        mutableState.update { it.copy(displayName = name, errorMessage = null) }
    }

    /**
     * Saves [text] locally as PENDING, then sends it. The first send opens the case and links its
     * id to the local thread. Refused while anonymity is off and no name is typed.
     */
    fun send(text: String) {
        val current = mutableState.value
        val body = text.trim()
        if (body.isEmpty() || current.isSending) return
        val name = current.displayName.trim()
        if (!current.anonymous && name.isEmpty()) {
            mutableState.update { it.copy(errorMessage = NAME_REQUIRED) }
            return
        }
        val local = thread ?: run {
            mutableState.update { it.copy(errorMessage = NOT_READY) }
            return
        }
        mutableState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val saved = try {
                    messages.send(local.id, body)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(errorMessage = SAVE_ERROR) }
                    return@launch
                }
                if (saved == null) {
                    mutableState.update { it.copy(errorMessage = READ_ONLY) }
                    return@launch
                }
                deliver(local, saved, current.anonymous, name)
            } finally {
                mutableState.update { it.copy(isSending = false) }
            }
        }
    }

    private suspend fun deliver(local: ConversationEntity, saved: MessageEntity, anonymous: Boolean, name: String) {
        val result = try {
            gateway.send(
                caseId = caseId,
                clientMessageId = saved.id,
                text = saved.body,
                anonymous = anonymous,
                displayName = if (anonymous) null else name,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            try {
                messages.markFailed(saved.id)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // The message stays PENDING locally; the error below still tells the survivor.
            }
            mutableState.update { it.copy(errorMessage = SEND_ERROR) }
            return
        }
        val opened = result.caseId != caseId
        caseId = result.caseId
        mutableState.update { it.copy(caseNumber = result.caseNumber) }
        listen(result.caseId)
        try {
            if (opened) messages.linkRemote(local.id, result.caseId)
            messages.markSent(saved.id)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // The server has the message; the case listener's replay marks the local row SENT.
        }
    }

    /** Mirrors every message of [remoteCaseId] into the local thread; staff replies arrive as incoming. */
    private fun listen(remoteCaseId: String) {
        if (listenedCaseId == remoteCaseId) return
        listener?.remove()
        listenedCaseId = remoteCaseId
        listener = gateway.listenCase(
            remoteCaseId,
            onUpdate = { summary, remote ->
                summary?.let { case -> mutableState.update { it.copy(caseNumber = case.caseNumber) } }
                viewModelScope.launch { remote.forEach { mirror(it) } }
            },
            onError = { mutableState.update { it.copy(errorMessage = LISTEN_ERROR) } },
        )
    }

    private suspend fun mirror(message: SupportMessage) {
        val local = thread ?: return
        try {
            messages.receiveRemote(local.id, message.id, message.body, message.sentAt, outgoing = !message.fromStaff)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // A malformed or unsavable message is skipped; the listener's next snapshot retries it.
        }
    }

    override fun onCleared() {
        listener?.remove()
        listener = null
        listenedCaseId = null
    }

    private fun MessageEntity.toUiModel() = ChatMessageUiModel(id, body, sentAt, outgoing, status)

    private companion object {
        val OPEN_ERROR = UiText.Resource(R.string.hidden_support_could_not_be_opened_please_try_3f3d)
        val NAME_REQUIRED = UiText.Resource(R.string.hidden_type_the_name_support_should_use_or_f14a)
        val NOT_READY = UiText.Resource(R.string.hidden_support_is_still_opening_try_again_in_4938)
        val SAVE_ERROR = UiText.Resource(R.string.hidden_message_could_not_be_saved_please_try_2819)
        val READ_ONLY = UiText.Resource(R.string.hidden_this_conversation_is_read_only_fae3)
        val SEND_ERROR = UiText.Resource(R.string.hidden_saved_on_this_device_but_it_could_f523)
        val LISTEN_ERROR = UiText.Resource(R.string.hidden_replies_from_support_could_not_be_loaded_e5ed)
    }
}
