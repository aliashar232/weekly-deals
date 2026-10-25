package ca.weeklydeals.app.ui.support

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.local.entity.DeliveryStatus
import ca.weeklydeals.app.data.support.ListenerHandle
import ca.weeklydeals.app.data.support.SupportCaseSummary
import ca.weeklydeals.app.data.support.SupportMessage
import ca.weeklydeals.app.data.support.SupportStaffGateway
import ca.weeklydeals.app.ui.dashboard.ChatMessageUiModel
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The staff support inbox. A case is identified only by its case number and, when the survivor
 * chose to give one, [SupportCaseSummary.displayName]; nothing else about the survivor exists here.
 * In [messages] the staff's own replies are `outgoing`.
 */
data class SupportInboxUiState(
    val cases: List<SupportCaseSummary> = emptyList(),
    val isLoading: Boolean = true,
    val selectedCaseId: String? = null,
    val selectedCase: SupportCaseSummary? = null,
    val messages: List<ChatMessageUiModel> = emptyList(),
    val isLoadingThread: Boolean = false,
    val isSending: Boolean = false,
    val errorMessage: UiText? = null,
)

/**
 * Support inbox for the admin role (#34, design doc 3.2.5.c and 3.3.6): every case by latest
 * activity, one case's thread, and replies. Admins skip the cover and PIN (design doc 3.2.4), so
 * this is the whole of their app. Reply text is never logged.
 */
class SupportInboxViewModel(
    private val gateway: SupportStaffGateway,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : ViewModel() {
    private val mutableState = MutableStateFlow(SupportInboxUiState())
    val state: StateFlow<SupportInboxUiState> = mutableState.asStateFlow()

    private val casesListener: ListenerHandle = gateway.listenCases(
        onUpdate = { cases ->
            mutableState.update { state ->
                state.copy(
                    cases = cases,
                    isLoading = false,
                    selectedCase = cases.firstOrNull { it.caseId == state.selectedCaseId } ?: state.selectedCase,
                )
            }
        },
        onError = { mutableState.update { it.copy(isLoading = false, errorMessage = CASES_ERROR) } },
    )
    private var caseListener: ListenerHandle? = null

    /** Opens [caseId]'s thread and listens to it; any previously open thread stops listening. */
    fun select(caseId: String) {
        if (mutableState.value.selectedCaseId == caseId) return
        caseListener?.remove()
        mutableState.update { state ->
            state.copy(
                selectedCaseId = caseId,
                selectedCase = state.cases.firstOrNull { it.caseId == caseId },
                messages = emptyList(),
                isLoadingThread = true,
                errorMessage = null,
            )
        }
        caseListener = gateway.listenCase(
            caseId,
            onUpdate = { summary, messages ->
                mutableState.update { state ->
                    // A late snapshot of a case that is no longer open must not replace the open thread.
                    if (state.selectedCaseId != caseId) {
                        state
                    } else {
                        state.copy(
                            selectedCase = summary ?: state.selectedCase,
                            messages = messages.map { it.toUiModel() },
                            isLoadingThread = false,
                        )
                    }
                }
            },
            onError = {
                mutableState.update { state ->
                    if (state.selectedCaseId != caseId) state
                    else state.copy(isLoadingThread = false, errorMessage = THREAD_ERROR)
                }
            },
        )
    }

    /** Back to the case list. */
    fun closeCase() {
        caseListener?.remove()
        caseListener = null
        mutableState.update {
            it.copy(selectedCaseId = null, selectedCase = null, messages = emptyList(), isLoadingThread = false, errorMessage = null)
        }
    }

    /** Replies in the open case with a fresh client message id; the reply arrives through the case listener. */
    fun reply(text: String) {
        val current = mutableState.value
        val body = text.trim()
        val caseId = current.selectedCaseId
        if (body.isEmpty() || caseId == null || current.isSending) return
        mutableState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                gateway.reply(caseId = caseId, clientMessageId = newId(), text = body)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(errorMessage = REPLY_ERROR) }
            } finally {
                mutableState.update { it.copy(isSending = false) }
            }
        }
    }

    override fun onCleared() {
        casesListener.remove()
        caseListener?.remove()
        caseListener = null
    }

    private fun SupportMessage.toUiModel() =
        ChatMessageUiModel(id = id, body = body, sentAt = sentAt, outgoing = fromStaff, status = DeliveryStatus.SENT)

    private companion object {
        val CASES_ERROR = UiText.Resource(R.string.hidden_support_cases_could_not_be_loaded_check_103a)
        val THREAD_ERROR = UiText.Resource(R.string.hidden_this_case_could_not_be_loaded_check_8be9)
        val REPLY_ERROR = UiText.Resource(R.string.hidden_the_reply_was_not_sent_please_try_dc97)
    }
}
