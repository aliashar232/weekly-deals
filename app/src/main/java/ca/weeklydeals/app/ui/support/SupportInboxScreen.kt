package ca.weeklydeals.app.ui.support

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.res.stringResource

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import ca.weeklydeals.app.data.support.SupportCaseSummary
import ca.weeklydeals.app.ui.dashboard.ChatMessageUiModel
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsDanger
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme

/**
 * Support staff inbox (#34): the case list, or the open case's thread with a reply box. A case is
 * labelled only by its case number and either stringResource(R.string.hidden_anonymous_9bed) or the name the survivor chose to give.
 */
@Composable
fun SupportInboxScreen(
    state: SupportInboxUiState,
    onSelectCase: (String) -> Unit,
    onBack: () -> Unit,
    onReply: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.hidden_support_inbox_611b),
                modifier = Modifier.weight(1f),
                color = DealsGreen,
                style = MaterialTheme.typography.titleLarge,
            )
            OutlinedButton(onClick = onSignOut, modifier = Modifier.testTag("supportInboxSignOut")) {
                Text(stringResource(R.string.hidden_sign_out_dc16))
            }
        }

        state.errorMessage?.let { message ->
            Text(
                message.asString(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("supportInboxError"),
                color = DealsDanger,
                fontSize = 13.sp,
            )
        }

        if (state.selectedCaseId == null) {
            CaseList(state, onSelectCase)
        } else {
            CaseThread(state, onBack, onReply)
        }
    }
}

@Composable
private fun ColumnScope.CaseList(
    state: SupportInboxUiState,
    onSelectCase: (String) -> Unit,
) {
    when {
        state.isLoading -> Column(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(color = DealsGreen)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.hidden_loading_cases_562c), color = DealsMuted)
        }

        state.cases.isEmpty() -> Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(28.dp).testTag("supportInboxEmpty"),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.hidden_no_support_cases_yet_f960),
                color = DealsGreen,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
        }

        else -> LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("supportCaseList"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.cases, key = SupportCaseSummary::caseId) { case ->
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { onSelectCase(case.caseId) }
                        .testTag("supportCase_${case.caseId}"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DealsBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(case.caseNumber, color = DealsText, fontWeight = FontWeight.SemiBold)
                            Text(case.label(), color = DealsMuted, fontSize = 13.sp)
                        }
                        Text(relativeTime(case.lastMessageAt), color = DealsMuted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.CaseThread(
    state: SupportInboxUiState,
    onBack: () -> Unit,
    onReply: (String) -> Unit,
) {
    var draft by remember(state.selectedCaseId) { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.lastIndex)
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(onClick = onBack, modifier = Modifier.testTag("supportInboxBack")) { Text(stringResource(R.string.hidden_back_b52b)) }
        Spacer(Modifier.width(12.dp))
        state.selectedCase?.let { case ->
            Column {
                Text(case.caseNumber, color = DealsText, fontWeight = FontWeight.SemiBold)
                Text(case.label(), color = DealsMuted, fontSize = 13.sp)
            }
        }
    }

    SupportThread(
        messages = state.messages,
        isLoading = state.isLoadingThread,
        emptyTitle = stringResource(R.string.hidden_no_messages_in_this_case_8be7),
        emptyBody = stringResource(R.string.hidden_replies_you_send_appear_here_02df),
        listState = listState,
    )

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier.weight(1f).testTag("supportReplyInput"),
            placeholder = { Text(stringResource(R.string.hidden_write_a_reply_0a58)) },
            maxLines = 4,
            enabled = !state.isSending,
            shape = RoundedCornerShape(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = {
                val message = draft.trim()
                if (message.isNotEmpty()) {
                    onReply(message)
                    draft = ""
                }
            },
            enabled = draft.isNotBlank() && !state.isSending,
            modifier = Modifier.height(52.dp).testTag("supportReplySend"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
        ) {
            Text(if (state.isSending) stringResource(R.string.hidden_sending_ceaf) else stringResource(R.string.hidden_reply_6c2b))
        }
    }
}

/** The only survivor identity staff ever see: the name they typed, or nothing. */
@Composable
private fun SupportCaseSummary.label(): String = displayName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.hidden_anonymous_9bed)

private fun relativeTime(at: Long): String =
    DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

@Preview(showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun SupportInboxListPreview() {
    WeeklyDealsTheme {
        SupportInboxScreen(
            state = SupportInboxUiState(
                isLoading = false,
                cases = listOf(
                    SupportCaseSummary("c1", "CASE-7KQ2MX", "open", null, 1_792_000_000_000),
                    SupportCaseSummary("c2", "CASE-P3H8ZD", "open", "Sam", 1_791_990_000_000),
                ),
            ),
            onSelectCase = {},
            onBack = {},
            onReply = {},
            onSignOut = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun SupportInboxThreadPreview() {
    WeeklyDealsTheme {
        SupportInboxScreen(
            state = SupportInboxUiState(
                isLoading = false,
                selectedCaseId = "c1",
                selectedCase = SupportCaseSummary("c1", "CASE-7KQ2MX", "open", null, 1_792_000_000_000),
                messages = listOf(
                    ChatMessageUiModel("one", "I need help finding a shelter.", 1_792_000_000_000, false, DeliveryStatus.SENT),
                    ChatMessageUiModel("two", "We can help. Are you safe right now?", 1_792_000_060_000, true, DeliveryStatus.SENT),
                ),
            ),
            onSelectCase = {},
            onBack = {},
            onReply = {},
            onSignOut = {},
        )
    }
}
