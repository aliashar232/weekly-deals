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

/** First match wins, so specific phrases come before broad words such as "code". */
private val helpRules: List<Pair<List<String>, Int>> = listOf(
    listOf("danger", "emergency help", "hurt", "scared", "peligro") to R.string.help_reply_emergency,
    listOf("alert code", "secret code", "código de alerta") to R.string.help_reply_alert_code,
    listOf("cancel") to R.string.help_reply_cancel,
    listOf("sos", "send an alert", "alert", "alerta") to R.string.help_reply_sos,
    listOf("location", "ubicación") to R.string.help_reply_location,
    listOf("medical", "allerg", "medication", "médic", "alergia") to R.string.help_reply_medical,
    listOf("erase", "wipe", "borrar") to R.string.help_reply_erase,
    listOf("change pin", "forgot", "reset", "passcode", "olvid") to R.string.help_reply_pin,
    listOf("history", "historial") to R.string.help_reply_history,
    listOf("document", "passport", "documento") to R.string.help_reply_documents,
    listOf("safety plan", "go-bag", "go bag") to R.string.help_reply_safety_plan,
    listOf("speak", "dictat", "microphone", "hablar") to R.string.help_reply_dictation,
    listOf("language", "spanish", "idioma", "español") to R.string.help_reply_language,
    listOf("dark", "theme", "appearance", "tema") to R.string.help_reply_appearance,
    listOf("disguise", "weather", "cover", "look like") to R.string.help_reply_disguise,
    listOf("wallet", "money", "funds", "dinero") to R.string.help_reply_wallet,
    listOf("address", "profile", "perfil") to R.string.help_reply_profile,
    listOf("rank", "priority", "order") to R.string.help_reply_contacts,
    listOf("pair", "invite", "trusted", "code", "contact") to R.string.help_chat_reply_pairing,
    listOf("message", "chat", "disappear", "mensaje") to R.string.help_chat_reply_messages,
    listOf("note", "incident", "photo", "nota") to R.string.help_chat_reply_notes,
    listOf("exit", "privacy", "pin", "lock", "salir") to R.string.help_chat_reply_privacy,
    listOf("resource", "support", "worker", "hotline", "shelter", "recurso") to R.string.help_chat_reply_resources,
)

class LocalAppGuide : HelpReplyProvider {
    override suspend fun answer(question: String, topic: HelpTopic?): HelpAnswer {
        val answer = when (topic) {
            HelpTopic.PAIRING -> R.string.help_chat_reply_pairing
            HelpTopic.MESSAGES -> R.string.help_chat_reply_messages
            HelpTopic.NOTES -> R.string.help_chat_reply_notes
            HelpTopic.PRIVACY -> R.string.help_chat_reply_privacy
            null -> {
                val normalized = question.lowercase(Locale.ROOT)
                helpRules.firstOrNull { (words, _) -> words.any(normalized::contains) }?.second
                    ?: R.string.help_chat_reply_fallback
            }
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
