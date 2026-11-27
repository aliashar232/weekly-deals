package ca.weeklydeals.app.ui.help

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.chapter.ChapterModule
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
    CHAPTER_MONEY(R.string.chapter_guide_prompt_money),
    CHAPTER_HOUSING(R.string.chapter_guide_prompt_housing),
    CHAPTER_LEGAL(R.string.chapter_guide_prompt_legal),
    CHAPTER_FRESH(R.string.chapter_guide_prompt_fresh),
    CHAPTER_CHILDREN_PETS(R.string.chapter_guide_prompt_children_pets),
}

data class HelpAnswer(
    @StringRes val textRes: Int? = null,
    val text: String? = null,
    val chapterModule: ChapterModule? = null,
)

data class HelpChatMessage(
    val id: Long,
    val fromGuide: Boolean,
    val text: String? = null,
    @StringRes val textRes: Int? = null,
    val chapterModule: ChapterModule? = null,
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

private data class HelpRule(
    val keywords: List<String>,
    @StringRes val replyRes: Int,
    val chapterModule: ChapterModule? = null,
)

/**
 * Short keywords ("cat", "pet", "sos") must match a whole word, so "location" never reads as "cat".
 * Longer keywords keep substring matching, which deliberate stems such as "allerg" rely on.
 */
internal fun keywordMatches(text: String, keyword: String): Boolean =
    if (keyword.length <= 4) Regex("(^|[^\\p{L}])" + Regex.escape(keyword) + "($|[^\\p{L}])").containsMatchIn(text)
    else text.contains(keyword)

/** First match wins, so specific phrases come before broad words such as "code". */
private val helpRules: List<HelpRule> = listOf(
    HelpRule(listOf("danger", "emergency help", "hurt", "scared", "peligro"), R.string.help_reply_emergency),
    HelpRule(
        listOf(
            "money to leave", "escaping abuse", "alberta supports", "housing benefit",
            "income support", "bank account", "credit alert", "benefits", "benefit",
            "dinero para salir", "beneficio",
        ),
        R.string.chapter_guide_reply_money,
        ChapterModule.MoneyBenefits,
    ),
    HelpRule(
        listOf(
            "break my lease", "break lease", "end my lease", "end lease", "safer spaces",
            "28-day", "28 day", "where can i stay", "second-stage", "second stage",
            "la salle", "wings", "moving out", "romper mi contrato", "donde quedarme", "dónde quedarme",
        ),
        R.string.chapter_guide_reply_housing,
        ChapterModule.HousingMoving,
    ),
    HelpRule(
        listOf(
            "protection order", "epo", "kbpo", "clare's law", "clares law",
            "legal aid", "court", "orden de protección", "orden de proteccion", "corte",
        ),
        R.string.chapter_guide_reply_legal,
        ChapterModule.LegalCourt,
    ),
    HelpRule(
        listOf(
            "i feel alone", "feel alone", "lonely", "overwhelmed", "warriors way",
            "intake call", "new phone", "new sim", "digital fresh start", "fresh start",
            "counselling", "counseling", "sace", "distress line",
            "me siento sola", "teléfono nuevo", "telefono nuevo",
        ),
        R.string.chapter_guide_reply_fresh,
        ChapterModule.FreshStart,
    ),
    HelpRule(
        listOf(
            "child", "children", "kids", "daycare", "pickup list", "custody", "parenting order",
            "safe word", "pet", "pets", "dog", "cat", "humane society", "spca",
            "hijos", "niños", "ninos", "mascotas", "mascota", "custodia",
        ),
        R.string.chapter_guide_reply_children_pets,
        ChapterModule.ChildrenPets,
    ),
    HelpRule(listOf("alert code", "secret code", "código de alerta"), R.string.help_reply_alert_code),
    HelpRule(listOf("cancel"), R.string.help_reply_cancel),
    HelpRule(listOf("sos", "send an alert", "alert", "alerta"), R.string.help_reply_sos),
    HelpRule(listOf("location", "ubicación"), R.string.help_reply_location),
    HelpRule(listOf("medical", "allerg", "medication", "médic", "alergia"), R.string.help_reply_medical),
    HelpRule(listOf("erase", "wipe", "borrar"), R.string.help_reply_erase),
    HelpRule(listOf("change pin", "forgot", "reset", "passcode", "olvid"), R.string.help_reply_pin),
    HelpRule(listOf("history", "historial"), R.string.help_reply_history),
    HelpRule(listOf("document", "passport", "documento"), R.string.help_reply_documents),
    HelpRule(listOf("safety plan", "go-bag", "go bag"), R.string.help_reply_safety_plan),
    HelpRule(listOf("speak", "dictat", "microphone", "hablar"), R.string.help_reply_dictation),
    HelpRule(listOf("language", "spanish", "idioma", "español"), R.string.help_reply_language),
    HelpRule(listOf("dark", "theme", "appearance", "tema"), R.string.help_reply_appearance),
    HelpRule(listOf("disguise", "weather", "cover", "look like"), R.string.help_reply_disguise),
    HelpRule(listOf("wallet", "money", "funds", "dinero"), R.string.help_reply_wallet),
    HelpRule(listOf("address", "profile", "perfil"), R.string.help_reply_profile),
    HelpRule(listOf("rank", "priority", "order"), R.string.help_reply_contacts),
    HelpRule(listOf("pair", "invite", "trusted", "code", "contact"), R.string.help_chat_reply_pairing),
    HelpRule(listOf("message", "chat", "disappear", "mensaje"), R.string.help_chat_reply_messages),
    HelpRule(listOf("note", "incident", "photo", "nota"), R.string.help_chat_reply_notes),
    HelpRule(listOf("exit", "privacy", "pin", "lock", "salir"), R.string.help_chat_reply_privacy),
    HelpRule(listOf("resource", "support", "worker", "hotline", "shelter", "recurso"), R.string.help_chat_reply_resources),
)

class LocalAppGuide : HelpReplyProvider {
    override suspend fun answer(question: String, topic: HelpTopic?): HelpAnswer {
        return when (topic) {
            HelpTopic.PAIRING -> HelpAnswer(textRes = R.string.help_chat_reply_pairing)
            HelpTopic.MESSAGES -> HelpAnswer(textRes = R.string.help_chat_reply_messages)
            HelpTopic.NOTES -> HelpAnswer(textRes = R.string.help_chat_reply_notes)
            HelpTopic.PRIVACY -> HelpAnswer(textRes = R.string.help_chat_reply_privacy)
            HelpTopic.CHAPTER_MONEY -> HelpAnswer(
                textRes = R.string.chapter_guide_reply_money,
                chapterModule = ChapterModule.MoneyBenefits,
            )
            HelpTopic.CHAPTER_HOUSING -> HelpAnswer(
                textRes = R.string.chapter_guide_reply_housing,
                chapterModule = ChapterModule.HousingMoving,
            )
            HelpTopic.CHAPTER_LEGAL -> HelpAnswer(
                textRes = R.string.chapter_guide_reply_legal,
                chapterModule = ChapterModule.LegalCourt,
            )
            HelpTopic.CHAPTER_FRESH -> HelpAnswer(
                textRes = R.string.chapter_guide_reply_fresh,
                chapterModule = ChapterModule.FreshStart,
            )
            HelpTopic.CHAPTER_CHILDREN_PETS -> HelpAnswer(
                textRes = R.string.chapter_guide_reply_children_pets,
                chapterModule = ChapterModule.ChildrenPets,
            )
            null -> {
                val normalized = question.lowercase(Locale.ROOT)
                val match = helpRules.firstOrNull { rule -> rule.keywords.any { keywordMatches(normalized, it) } }
                if (match != null) {
                    HelpAnswer(textRes = match.replyRes, chapterModule = match.chapterModule)
                } else {
                    HelpAnswer(textRes = R.string.help_chat_reply_fallback)
                }
            }
        }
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
                    messages = _state.value.messages + HelpChatMessage(++nextId, fromGuide = true, text = answer.text, textRes = answer.textRes, chapterModule = answer.chapterModule),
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
