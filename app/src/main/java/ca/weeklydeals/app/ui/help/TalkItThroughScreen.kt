package ca.weeklydeals.app.ui.help

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.supportchat.ChatTurn
import ca.weeklydeals.app.data.supportchat.SupportChat
import ca.weeklydeals.app.data.supportchat.SupportChatClient
import ca.weeklydeals.app.ui.theme.DealsBubble
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Opt-in "Talk it through" chat. The conversation lives only in this
 * composition. Quick Exit discards the conversation. Consent is an encrypted device preference.
 * Only the last [SupportChat.MAX_TURNS] turns are sent.
 */
@Composable
fun TalkItThroughScreen(
    client: SupportChatClient,
    onUseOfflineGuide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val turns = remember { mutableStateListOf<ChatTurn>() }
    val settings = LocalBetaSettings.current
    val openWorker = LocalWorkerRoute.current
    var consented by remember { mutableStateOf(settings?.state?.value?.betaAccepted == true) }
    var generation by remember { mutableStateOf(0) }
    var replyJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    if (!consented) {
        Column(
            modifier.fillMaxSize().padding(20.dp).testTag("talkConsent"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.talk_title), style = MaterialTheme.typography.titleLarge, color = DealsGreen)
            Text(stringResource(R.string.wwf_beta_notice), color = DealsText, style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.wwf_pii), color = DealsMuted, style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = { consented = true; scope.launch { settings?.acceptBeta() } },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("talkConsentAccept"),
            ) { Text(stringResource(R.string.talk_consent_accept)) }
            OutlinedButton(
                onClick = onUseOfflineGuide,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.wwf_back)) }
        }
        return
    }

    LaunchedEffect(turns.size, busy) {
        if (turns.isNotEmpty()) listState.animateScrollToItem(turns.size - 1)
    }
    val personalInfo = SupportChat.containsPersonalInfo(draft)

    fun send() {
        val text = draft.trim()
        if (busy || text.isEmpty() || SupportChat.containsPersonalInfo(text)) return
        draft = ""
        failed = false
        turns.add(ChatTurn(fromUser = true, text = text))
        busy = true
        val requestGeneration = generation
        replyJob = scope.launch {
            try {
                val reply = client.reply(turns.toList())
                if (generation == requestGeneration) turns.add(ChatTurn(fromUser = false, text = reply))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (generation == requestGeneration) failed = true
            } finally {
                if (generation == requestGeneration) busy = false
            }
        }
    }

    Column(modifier.fillMaxSize().imePadding().testTag("talkChat")) {
        Text(stringResource(R.string.wwf_beta), style = MaterialTheme.typography.labelLarge)
        Row {
            TextButton(onClick = {
                generation++
                replyJob?.cancel()
                turns.clear()
                draft = ""
                failed = false
                busy = false
            }) { Text(stringResource(R.string.wwf_clear_chat)) }
            if (openWorker != null) TextButton(onClick = openWorker) { Text(stringResource(R.string.wwf_worker)) }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(color = DealsSoftGreen, shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.talk_intro), color = DealsText, style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(R.string.talk_privacy_reminder), color = DealsMuted, style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(R.string.talk_danger_note), color = DealsText, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            items(turns.toList()) { turn ->
                if (turn.fromUser && WwfDangerCues.matches(turn.text)) ca.weeklydeals.app.ui.checkin.CrisisCard()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (turn.fromUser) Arrangement.End else Arrangement.Start) {
                    Surface(
                        Modifier.fillMaxWidth(0.92f),
                        shape = RoundedCornerShape(20.dp),
                        color = if (turn.fromUser) DealsSoftGreen else DealsBubble,
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (!turn.fromUser) {
                                Text(stringResource(R.string.talk_ai_label), style = MaterialTheme.typography.labelSmall, color = DealsMuted)
                            }
                            Text(turn.text, color = DealsText, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            item {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("talkLoading"), color = DealsGreen)
                if (failed) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(R.string.talk_offline),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("talkError"),
                        )
                        TextButton(onClick = onUseOfflineGuide) { Text(stringResource(R.string.talk_use_offline)) }
                    }
                }
            }
        }
        if (WwfDangerCues.matches(draft)) ca.weeklydeals.app.ui.checkin.CrisisCard()
        if (personalInfo) {
            Text(
                stringResource(R.string.talk_pii_warning),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 20.dp).testTag("talkPiiWarning"),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(SupportChat.MAX_INPUT_LENGTH) },
                modifier = Modifier.weight(1f).testTag("talkInput"),
                placeholder = { Text(stringResource(R.string.talk_input_hint)) },
                shape = RoundedCornerShape(18.dp),
                maxLines = 4,
                enabled = !busy,
            )
            Button(
                onClick = ::send,
                enabled = !busy && draft.isNotBlank() && !personalInfo,
                modifier = Modifier.heightIn(min = 56.dp).testTag("talkSend"),
            ) { Text(stringResource(R.string.talk_send)) }
        }
    }
}
