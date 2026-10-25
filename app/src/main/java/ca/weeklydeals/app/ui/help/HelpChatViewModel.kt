package ca.weeklydeals.app.ui.help

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.R
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class HelpTopic(@StringRes val promptRes: Int) {
    PAIRING(R.string.help_chat_prompt_pairing),
    MESSAGES(R.string.help_chat_prompt_messages),
    NOTES(R.string.help_chat_prompt_notes),
    PRIVACY(R.string.help_chat_prompt_privacy),
}

data class HelpAnswer(@StringRes val textRes: Int? = null, val text: String? = null)

data class HelpChatMessage(
    val id: Long,
    val fromGuide: Boolean,
    val text: String? = null,
    @StringRes val textRes: Int? = null,
)

data class HelpChatUiState(
    val messages: List<HelpChatMessage> = emptyList(),
    val isLoading: Boolean = false,
    val hasError: Boolean = false,
    val isLocalGuide: Boolean = true,
)

/** Optional service seam. The bundled implementation never sends a question over the network. */
fun interface HelpReplyProvider {
    suspend fun answer(question: String, topic: HelpTopic?): HelpAnswer
}

class LocalAppGuide : HelpReplyProvider {
    override suspend fun answer(question: String, topic: HelpTopic?): HelpAnswer {
        val normalized = question.lowercase(Locale.ROOT)
        val answer = when {
            topic == HelpTopic.PAIRING || listOf("pair", "invite", "trusted", "code").any(normalized::contains) -> R.string.help_chat_reply_pairing
            topic == HelpTopic.MESSAGES || listOf("message", "chat", "disappear").any(normalized::contains) -> R.string.help_chat_reply_messages
            topic == HelpTopic.NOTES || listOf("note", "incident", "photo").any(normalized::contains) -> R.string.help_chat_reply_notes
            topic == HelpTopic.PRIVACY || listOf("exit", "privacy", "pin", "lock").any(normalized::contains) -> R.string.help_chat_reply_privacy
            listOf("resource", "support", "worker").any(normalized::contains) -> R.string.help_chat_reply_resources
            else -> R.string.help_chat_reply_fallback
        }
        return HelpAnswer(textRes = answer)
    }
}

/** Kept in memory only. Create this with the private dashboard and clear it when that closes. */
class HelpChatViewModel(
    private val replies: HelpReplyProvider = LocalAppGuide(),
    isLocalGuide: Boolean = true,
) : ViewModel() {
    private val _state = MutableStateFlow(HelpChatUiState(isLocalGuide = isLocalGuide))
    val state: StateFlow<HelpChatUiState> = _state.asStateFlow()
    private var nextId = 0L
    private var failedRequest: Pair<String, HelpTopic?>? = null

    fun send(question: String, topic: HelpTopic? = null) {
        val trimmed = question.trim()
        if (trimmed.isEmpty() || _state.value.isLoading) return
        _state.value = _state.value.copy(
            messages = _state.value.messages + HelpChatMessage(++nextId, fromGuide = false, text = trimmed),
        )
        request(trimmed, topic)
    }

    fun retry() {
        if (_state.value.isLoading) return
        failedRequest?.let { (question, topic) -> request(question, topic) }
    }

    private fun request(question: String, topic: HelpTopic?) {
        _state.value = _state.value.copy(isLoading = true, hasError = false)
        failedRequest = question to topic
        viewModelScope.launch {
            try {
                val answer = replies.answer(question, topic)
                check(answer.textRes != null || !answer.text.isNullOrBlank())
                _state.value = _state.value.copy(
                    messages = _state.value.messages + HelpChatMessage(++nextId, fromGuide = true, text = answer.text, textRes = answer.textRes),
                    isLoading = false,
                )
                failedRequest = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.value = _state.value.copy(isLoading = false, hasError = true)
            }
        }
    }
}
