package ca.weeklydeals.app.ui.dashboard

import java.text.DateFormat
import java.util.Date
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.data.local.entity.DeliveryStatus
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.components.DictationStatus
import ca.weeklydeals.app.ui.components.dictationIcon
import ca.weeklydeals.app.ui.components.isDictating
import ca.weeklydeals.app.ui.text.UiText
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsBubble
import ca.weeklydeals.app.ui.theme.DealsDanger
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsOnWarning
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.DealsWarning
import ca.weeklydeals.app.ui.theme.DealsWarningBorder
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme

data class ChatMessageUiModel(
    val id: String,
    val body: String,
    val sentAt: Long,
    val outgoing: Boolean,
    val status: DeliveryStatus,
    val expiresAt: Long? = null,
)

data class ChatThreadUiModel(
    val id: String,
    val label: String,
)

data class ChatUiState(
    val messages: List<ChatMessageUiModel> = emptyList(),
    val threads: List<ChatThreadUiModel> = emptyList(),
    val selectedThreadId: String? = null,
    val isLoading: Boolean = false,
    val isSending: Boolean = false,
    val errorMessage: UiText? = null,
    val connectionMessage: UiText? = null,
    val canSend: Boolean = false,
    val unpairedContacts: List<TrustedContactUiModel> = emptyList(),
    val isRefreshingPairings: Boolean = false,
    val selectedExpiry: ChatExpiryOption = ChatExpiryOption.OFF,
)

@Composable
fun ChatScreen(
    state: ChatUiState,
    onSendMessage: (String) -> Unit,
    voiceContext: ca.weeklydeals.app.data.voice.VoiceChatContext? = null,
    onSelectThread: (String) -> Unit = {},
    onRefreshPairings: () -> Unit = {},
    onOpenContacts: () -> Unit = {},
    onOpenArchive: () -> Unit = {},
    onArchiveConversation: () -> Unit = {},
    onSelectExpiry: (ChatExpiryOption) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var voiceBusy by remember(state.selectedThreadId) { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    // A new id per thread: changing thread ends the dictation, so speech can't land in another chat.
    val dictationField = "chat_${state.selectedThreadId}"
    val dictating = isDictating(dictationField)
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { onRefreshPairings() }
    LaunchedEffect(state.selectedThreadId) { draft = "" }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.lastIndex)
    }

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Button(onClick = onOpenArchive, modifier = Modifier.testTag("openArchives")) { Text(stringResource(R.string.chat_archives)) }
            TextButton(onClick = onArchiveConversation, enabled = state.selectedThreadId != null && !state.isSending && !voiceBusy && !state.isRefreshingPairings,
                modifier = Modifier.testTag("archiveConversation")) { Text(stringResource(R.string.chat_archive_conversation)) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRefreshPairings, enabled = !state.isRefreshingPairings && !state.isSending,
                modifier = Modifier.testTag("refreshMessageContacts")) { Text(stringResource(R.string.chat_refresh_connections)) }
            Button(onClick = onOpenContacts, modifier = Modifier.testTag("messageContacts")) { Text(stringResource(R.string.chat_trusted_contacts)) }
        }
        if (state.unpairedContacts.isNotEmpty()) {
            Text(stringResource(R.string.chat_unpaired_contacts, state.unpairedContacts.joinToString { it.name }),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("unpairedMessageContacts"), fontSize = 12.sp)
        }

        Text(
            stringResource(R.string.chat_disappearing_messages),
            modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = DealsText,
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChatExpiryOption.entries.forEach { option ->
                FilterChip(
                    selected = state.selectedExpiry == option,
                    onClick = { onSelectExpiry(option) },
                    enabled = !state.isSending && !voiceBusy,
                    label = { Text(stringResource(option.labelRes)) },
                    modifier = Modifier.testTag("chatExpiry_${option.name}"),
                )
            }
        }
        Text(
            stringResource(R.string.chat_expiry_explanation),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            style = MaterialTheme.typography.bodySmall,
            color = DealsMuted,
        )
        state.connectionMessage?.let { message ->
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                color = DealsWarning,
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, DealsWarningBorder),
            ) {
                Text(
                    message.asString(),
                    modifier = Modifier.padding(12.dp),
                    color = DealsOnWarning,
                    fontSize = 12.sp,
                )
            }
        }

        if (state.threads.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.threads.forEach { thread ->
                    FilterChip(
                        selected = thread.id == state.selectedThreadId,
                        onClick = { draft = ""; onSelectThread(thread.id) },
                        enabled = !state.isSending && !voiceBusy && !state.isRefreshingPairings,
                        label = { Text(thread.label) },
                        modifier = Modifier.testTag("chatThread_${thread.id}"),
                    )
                }
            }
        }

        state.errorMessage?.let { message ->
            Text(
                message.asString(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("chatError"),
                color = DealsDanger,
                fontSize = 13.sp,
            )
        }

        when {
            state.isLoading -> Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = DealsGreen)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.chat_loading), color = DealsMuted)
            }

            state.messages.isEmpty() -> Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(28.dp)
                    .testTag("chatEmptyState"),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.chat_no_messages),
                    color = DealsGreen,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.chat_empty_body),
                    color = DealsMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("chatMessageList"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.messages, key = ChatMessageUiModel::id) { message ->
                    ChatMessageBubble(message, voiceContext.takeIf { !voiceBusy && !state.isSending })
                }
            }
        }

        key(state.selectedThreadId) {
            ca.weeklydeals.app.ui.voice.VoiceComposer(voiceContext,
                enabled = state.canSend && !state.isSending && !state.isRefreshingPairings,
                dictating = dictating, onBusy = { voiceBusy = it })
        }
        DictationStatus(dictationField, Modifier.padding(horizontal = 18.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                readOnly = dictating,
                trailingIcon = dictationIcon(dictationField, draft, { draft = it }, enabled = !state.isSending && !voiceBusy),
                modifier = Modifier.weight(1f).testTag("chatMessageInput"),
                placeholder = { Text(stringResource(R.string.chat_write_message)) },
                maxLines = 4,
                enabled = !state.isSending && !voiceBusy,
                shape = RoundedCornerShape(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    val message = draft.trim()
                    if (message.isNotEmpty()) {
                        onSendMessage(message)
                        draft = ""
                    }
                },
                enabled = draft.isNotBlank() && !voiceBusy && !dictating && !state.isSending && !voiceBusy && !state.isRefreshingPairings && state.canSend,
                modifier = Modifier.height(52.dp).testTag("chatSendButton"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            ) {
                Text(stringResource(if (state.isSending) R.string.chat_saving else R.string.chat_send))
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(message: ChatMessageUiModel, voiceContext: ca.weeklydeals.app.data.voice.VoiceChatContext? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.outgoing) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(.82f),
            color = if (message.outgoing) DealsSoftGreen else DealsBubble,
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomEnd = if (message.outgoing) 4.dp else 16.dp,
                bottomStart = if (message.outgoing) 16.dp else 4.dp,
            ),
            border = androidx.compose.foundation.BorderStroke(1.dp, DealsBorder),
        ) {
            Column(Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                if (message.body.startsWith(ca.weeklydeals.app.data.voice.VoiceEnvelope.PREFIX))
                    ca.weeklydeals.app.ui.voice.VoiceMessageContent(message.body, message.id, message.outgoing, message.status, voiceContext)
                else Text(message.body, color = DealsText, style = MaterialTheme.typography.bodyMedium)
                if (message.expiresAt != null) {
                    Text(
                        stringResource(R.string.chat_expires_at, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(message.expiresAt))),
                        color = DealsMuted,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.testTag("chatMessageExpiry_${message.id}"),
                    )
                }
                Spacer(Modifier.height(5.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.sentAt)),
                        color = DealsMuted,
                        fontSize = 10.sp,
                    )
                    if (message.outgoing) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(when (message.status) {
                                DeliveryStatus.UPLOADING -> R.string.voice_uploading
                                DeliveryStatus.PENDING -> R.string.chat_saved_locally
                                DeliveryStatus.SENT -> R.string.chat_sent
                                DeliveryStatus.FAILED -> R.string.chat_not_sent
                            }),
                            color = if (message.status == DeliveryStatus.FAILED) DealsDanger else DealsMuted,
                            fontSize = 10.sp,
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun ChatEmptyPreview() {
    WeeklyDealsTheme { ChatScreen(state = ChatUiState(), onSendMessage = {}) }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun ChatMessagesPreview() {
    WeeklyDealsTheme {
        ChatScreen(
            state = ChatUiState(
                connectionMessage = null,
                messages = listOf(
                    ChatMessageUiModel("one", "Are you somewhere safe?", 1_792_000_000_000, false, DeliveryStatus.SENT),
                    ChatMessageUiModel("two", "Yes, I am with Morgan.", 1_792_000_060_000, true, DeliveryStatus.SENT),
                ),
            ),
            onSendMessage = {},
        )
    }
}
