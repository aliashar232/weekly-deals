package ca.weeklydeals.app.ui.help

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.supportchat.GroqChatClient
import ca.weeklydeals.app.data.chapter.ChapterModule
import ca.weeklydeals.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

enum class AssistantMode { Shopping, Guide }

fun interface AssistantGateway {
    suspend fun answer(mode: AssistantMode, questionOrTopic: String): String
}

private data class AssistantMessage(
    val text: String,
    val fromAssistant: Boolean,
    val source: String,
    val chapterModule: ChapterModule? = null,
)

/** All chat state and consent live only in this composition, never in a saved state or database. */
@Composable
fun AssistantScreen(
    mode: AssistantMode, gateway: AssistantGateway?, signedIn: Boolean = true,
    modifier: Modifier = Modifier, onClose: (() -> Unit)? = null,
    onOpenChapterModule: ((ChapterModule) -> Unit)? = null,
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var consent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf(emptyList<AssistantMessage>()) }
    var error by remember { mutableStateOf<String?>(null) }
    val guide = mode == AssistantMode.Guide
    var talking by remember { mutableStateOf(false) }
    val talkAvailable = guide && BuildConfig.GROQ_API_KEY.isNotBlank() &&
        BuildConfig.SUPPORT_CHAT_URL.isNotBlank() && BuildConfig.SUPPORT_CHAT_MODEL.isNotBlank()
    if (talking && talkAvailable) {
        val client = remember { GroqChatClient(BuildConfig.GROQ_API_KEY, BuildConfig.SUPPORT_CHAT_URL, BuildConfig.SUPPORT_CHAT_MODEL) }
        TalkItThroughScreen(client, onUseOfflineGuide = { talking = false }, modifier = modifier)
        return
    }

    fun ask(text: String, topic: String? = null, localTopic: HelpTopic? = null) {
        if (busy || text.isBlank()) return
        val online = consent && (!guide || topic != null)
        messages = (messages + AssistantMessage(text.trim(), false, "")).takeLast(30)
        error = null
        busy = true
        scope.launch {
            try {
                var chapterModule: ChapterModule? = null
                val reply = if (online) {
                    checkNotNull(gateway).answer(mode, topic ?: text.trim())
                } else if (guide) {
                    val answer = LocalAppGuide().answer(text, localTopic)
                    chapterModule = answer.chapterModule
                    answer.text ?: resources.getString(checkNotNull(answer.textRes))
                } else {
                    "Browse the collection, save a find with its heart, or add it to your cart. Amazon.ca confirms the current price and availability before you pay. Turn on online help for general product questions."
                }
                messages = (messages + AssistantMessage(reply, true, if (online) "Gemini · AI-generated" else "Local app guide")).takeLast(30)
                if (chapterModule != null) {
                    messages = messages.dropLast(1) + messages.last().copy(chapterModule = chapterModule)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                error = "Online help isn’t available right now. Its free-use limit may have been reached. You can try later or use local help."
            } finally { busy = false }
        }
    }
    LaunchedEffect(messages.size, busy, error) { if (messages.isNotEmpty()) list.animateScrollToItem(messages.size.coerceAtMost(list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)) }

    Column(modifier.fillMaxSize().imePadding()) {
        if (onClose != null) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("← Back") }
            Text("Shopping assistant", style = MaterialTheme.typography.titleMedium)
        }
        LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth().testTag("assistantMessages"),
            contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Surface(color = DealsSoftGreen, shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.padding(20.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (guide) "A little guidance, at your pace." else "Let’s narrow it down.", style = MaterialTheme.typography.titleLarge, color = DealsGreen)
                        Text(if (guide) "Ask typed questions locally, or turn on Gemini for the app-help topics below. Online topics send only a fixed help question—not what you type, your PIN, messages or saved records."
                        else "Get general shopping suggestions. The assistant cannot see your account, saved items or cart, and cannot place orders.", color = DealsText, style = MaterialTheme.typography.bodyMedium)
                        Text("Online help sends questions to Google’s free Gemini service, which may use them to improve its products. Never include personal or sensitive information. AI answers can be wrong.", color = DealsMuted, style = MaterialTheme.typography.bodySmall)
                        if (!signedIn) Text("Sign in from Account to use online help.", color = DealsGreen)
                        else if (gateway == null) Text("Online help is not configured. Local app help is available.", color = DealsMuted)
                        else Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Online help with Gemini", color = DealsText, fontWeight = FontWeight.Medium)
                                Text(if (consent) "Enabled for this visit" else "Off · local help only", style = MaterialTheme.typography.bodySmall, color = DealsMuted)
                            }
                            Switch(checked = consent, onCheckedChange = { consent = it }, enabled = !busy, modifier = Modifier.testTag("assistantConsent"))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (talkAvailable) {
                    Button(
                        onClick = { talking = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("talkEntry"),
                    ) { Text(stringResource(R.string.talk_entry)) }
                    Text(stringResource(R.string.talk_entry_hint), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
                    Spacer(Modifier.height(8.dp))
                }
                if (guide) {
                    val topics = listOf(Triple("Pairing a trusted contact", "pairing", HelpTopic.PAIRING), Triple("Messaging my contacts", "messages", HelpTopic.MESSAGES), Triple("Notes and incidents", "notes", HelpTopic.NOTES), Triple("Privacy and Quick Exit", "privacy", HelpTopic.PRIVACY))
                    topics.forEach { (label, topic, localTopic) ->
                        OutlinedButton(onClick = { ask(label, topic, localTopic) }, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("helpPrompt_${localTopic.name}")) { Text(label) }
                    }
                    val chapterTopics = listOf(
                        R.string.chapter_guide_prompt_money to HelpTopic.CHAPTER_MONEY,
                        R.string.chapter_guide_prompt_housing to HelpTopic.CHAPTER_HOUSING,
                        R.string.chapter_guide_prompt_legal to HelpTopic.CHAPTER_LEGAL,
                        R.string.chapter_guide_prompt_fresh to HelpTopic.CHAPTER_FRESH,
                        R.string.chapter_guide_prompt_children_pets to HelpTopic.CHAPTER_CHILDREN_PETS,
                    )
                    chapterTopics.forEach { (labelRes, localTopic) ->
                        val label = stringResource(labelRes)
                        OutlinedButton(
                            onClick = { ask(label, topic = null, localTopic = localTopic) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().testTag("helpPrompt_${localTopic.name}"),
                        ) { Text(label) }
                    }
                } else {
                    listOf("What should I check before buying headphones?", "How do I use saved finds and my cart?").forEach { prompt ->
                        OutlinedButton(onClick = { ask(prompt) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(prompt) }
                    }
                }
            }
            items(messages) { message ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.fromAssistant) Arrangement.Start else Arrangement.End) {
                    Surface(Modifier.fillMaxWidth(.92f).animateContentSize(), shape = RoundedCornerShape(20.dp), color = if (message.fromAssistant) DealsBubble else DealsSoftGreen) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (message.source.isNotEmpty()) Text(message.source, style = MaterialTheme.typography.labelSmall, color = DealsMuted)
                            Text(message.text, color = DealsText, style = MaterialTheme.typography.bodyMedium)
                            val targetModule = message.chapterModule
                            if (message.fromAssistant && targetModule != null && onOpenChapterModule != null) {
                                val buttonRes = when (targetModule) {
                                    ChapterModule.MoneyBenefits -> R.string.chapter_guide_open_money
                                    ChapterModule.HousingMoving -> R.string.chapter_guide_open_housing
                                    ChapterModule.LegalCourt -> R.string.chapter_guide_open_legal
                                    ChapterModule.FreshStart -> R.string.chapter_guide_open_fresh
                                    ChapterModule.ChildrenPets -> R.string.chapter_guide_open_children_pets
                                }
                                OutlinedButton(
                                    onClick = { onOpenChapterModule(targetModule) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("guideOpenChapter_${targetModule.name}"),
                                ) {
                                    Text(stringResource(buttonRes))
                                }
                            }
                        }
                    }
                }
            }
            item {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("assistantLoading"), color = DealsGreen)
                error?.let { text ->
                    Text(text, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("assistantError"))
                    TextButton(onClick = { consent = false; error = null; ask(if (guide) "How do I use this app?" else "How do I shop?") }) { Text("Use local help") }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(draft, { draft = it.take(400) }, Modifier.weight(1f).testTag("assistantInput"),
                placeholder = { Text(if (guide) "Ask local app help…" else "Ask a general shopping question…") }, shape = RoundedCornerShape(18.dp), maxLines = 3, enabled = !busy)
            Button(onClick = { val text = draft; draft = ""; ask(text) }, enabled = !busy && draft.isNotBlank(), modifier = Modifier.heightIn(min = 56.dp).testTag("assistantSend")) { Text("Ask") }
        }
    }
}
