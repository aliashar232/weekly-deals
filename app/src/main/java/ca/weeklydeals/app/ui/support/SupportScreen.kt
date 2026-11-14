package ca.weeklydeals.app.ui.support

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.res.stringResource

import java.text.DateFormat
import java.util.Date
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.data.local.entity.DeliveryStatus
import ca.weeklydeals.app.ui.dashboard.ChatMessageUiModel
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

/**
 * The survivor's anonymous support thread (#34, design doc 3.2.5.c). Shown inside the unlocked
 * dashboard, whose top bar already carries Quick Exit, so this screen has none of its own.
 */
@Composable
fun SupportScreen(
    state: SupportUiState,
    onToggleAnonymous: (Boolean) -> Unit,
    onNameChange: (String) -> Unit,
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val nameMissing = !state.anonymous && state.displayName.isBlank()

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.lastIndex)
    }

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            color = DealsWarning,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, DealsWarningBorder),
        ) {
            Text(
                stringResource(R.string.hidden_support_staff_see_only_a_case_number_94e3),
                modifier = Modifier.padding(12.dp).testTag("supportExplanation"),
                color = DealsOnWarning,
                fontSize = 12.sp,
            )
        }

        state.caseNumber?.let { caseNumber ->
            Text(
                stringResource(R.string.hidden_support_case_number, caseNumber),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp).testTag("supportCaseNumber"),
                color = DealsGreen,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.hidden_stay_anonymous_e42d), modifier = Modifier.weight(1f), color = DealsText)
            Switch(
                checked = state.anonymous,
                onCheckedChange = onToggleAnonymous,
                enabled = !state.isSending,
                modifier = Modifier.testTag("supportAnonymousToggle"),
            )
        }

        if (!state.anonymous) {
            OutlinedTextField(
                value = state.displayName,
                onValueChange = onNameChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("supportDisplayName"),
                label = { Text(stringResource(R.string.hidden_name_support_should_use_f781)) },
                singleLine = true,
                enabled = !state.isSending,
                isError = nameMissing,
                shape = RoundedCornerShape(16.dp),
            )
        }

        state.errorMessage?.let { message ->
            Text(
                message.asString(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("supportError"),
                color = DealsDanger,
                fontSize = 13.sp,
            )
        }

        SupportThread(
            messages = state.messages,
            isLoading = state.isLoading,
            emptyTitle = stringResource(R.string.hidden_no_messages_yet_c049),
            emptyBody = stringResource(R.string.hidden_write_to_a_support_worker_your_messages_e361),
            listState = listState,
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f).testTag("supportInput"),
                placeholder = { Text(stringResource(R.string.hidden_write_to_support_d58f)) },
                maxLines = 4,
                enabled = !state.isSending,
                shape = RoundedCornerShape(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    val message = draft.trim()
                    if (message.isNotEmpty()) {
                        onSend(message)
                        draft = ""
                    }
                },
                enabled = draft.isNotBlank() && !state.isSending && !state.isLoading && !nameMissing,
                modifier = Modifier.height(52.dp).testTag("supportSend"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            ) {
                Text(if (state.isSending) stringResource(R.string.hidden_sending_ceaf) else stringResource(R.string.hidden_send_9bc2))
            }
        }
    }
}

/** Loading, empty state or the message list of a support case; shared by survivor and staff screens. */
@Composable
internal fun ColumnScope.SupportThread(
    messages: List<ChatMessageUiModel>,
    isLoading: Boolean,
    emptyTitle: String,
    emptyBody: String,
    listState: LazyListState,
) {
    when {
        isLoading -> Column(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(color = DealsGreen)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.hidden_opening_the_conversation_e03f), color = DealsMuted)
        }

        messages.isEmpty() -> Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(28.dp).testTag("supportEmptyState"),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                emptyTitle,
                color = DealsGreen,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                emptyBody,
                color = DealsMuted,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }

        else -> LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("supportMessageList"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(messages, key = ChatMessageUiModel::id) { message ->
                SupportMessageBubble(message)
            }
        }
    }
}

/** Same bubble as the paired chat: the viewer's own messages on the right, with delivery state. */
@Composable
private fun SupportMessageBubble(message: ChatMessageUiModel) {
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
            border = BorderStroke(1.dp, DealsBorder),
        ) {
            Column(Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                Text(message.body, color = DealsText, style = MaterialTheme.typography.bodyMedium)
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
                            when (message.status) {
                                DeliveryStatus.UPLOADING -> stringResource(R.string.voice_uploading)
                                DeliveryStatus.PENDING -> stringResource(R.string.hidden_saved_locally_sending_2e21)
                                DeliveryStatus.SENT -> stringResource(R.string.hidden_sent_35f4)
                                DeliveryStatus.FAILED -> stringResource(R.string.hidden_not_sent_587c)
                            },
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
private fun SupportEmptyPreview() {
    WeeklyDealsTheme {
        SupportScreen(
            state = SupportUiState(isLoading = false),
            onToggleAnonymous = {},
            onNameChange = {},
            onSend = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun SupportNamedPreview() {
    WeeklyDealsTheme {
        SupportScreen(
            state = SupportUiState(
                isLoading = false,
                anonymous = false,
                displayName = "Sam",
                caseNumber = "CASE-7KQ2MX",
                messages = listOf(
                    ChatMessageUiModel("one", "I need help finding a shelter.", 1_792_000_000_000, true, DeliveryStatus.SENT),
                    ChatMessageUiModel("two", "We can help. Are you safe right now?", 1_792_000_060_000, false, DeliveryStatus.SENT),
                ),
            ),
            onToggleAnonymous = {},
            onNameChange = {},
            onSend = {},
        )
    }
}
