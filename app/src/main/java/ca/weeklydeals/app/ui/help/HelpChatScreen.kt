package ca.weeklydeals.app.ui.help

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.theme.DealsBubble
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText

/** Renders inside the private dashboard, which supplies its Quick Exit and page title. */
@Composable
fun HelpChatScreen(
    state: HelpChatUiState,
    onSend: (String, HelpTopic?) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.size, state.isLoading, state.hasError) {
        // One introductory item precedes the messages; the final item holds progress/error.
        if (state.messages.isNotEmpty() || state.isLoading || state.hasError) {
            listState.animateScrollToItem(state.messages.size + 1)
        }
    }
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("helpChatMessages"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.isLocalGuide) {
                        Surface(color = DealsSoftGreen, shape = RoundedCornerShape(14.dp)) {
                            Text(stringResource(R.string.help_chat_local_notice), modifier = Modifier.padding(14.dp).testTag("helpChatLocalNotice"), style = MaterialTheme.typography.bodySmall, color = DealsText)
                        }
                    }
                    if (state.messages.isEmpty()) {
                        Text(stringResource(R.string.help_chat_empty_title), style = MaterialTheme.typography.titleMedium, color = DealsGreen)
                        Text(stringResource(R.string.help_chat_empty_body), color = DealsMuted)
                    }
                    HelpTopic.entries.forEach { topic ->
                        val prompt = stringResource(topic.promptRes)
                        OutlinedButton(onClick = { onSend(prompt, topic) }, enabled = !state.isLoading, modifier = Modifier.fillMaxWidth().testTag("helpPrompt_${topic.name}")) {
                            Text(prompt)
                        }
                    }
                }
            }
            items(state.messages, key = HelpChatMessage::id) { message ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.fromGuide) Arrangement.Start else Arrangement.End) {
                    Surface(modifier = Modifier.fillMaxWidth(.88f), color = if (message.fromGuide) DealsBubble else DealsSoftGreen, shape = RoundedCornerShape(14.dp)) {
                        Text(message.textRes?.let { stringResource(it) } ?: message.text.orEmpty(), modifier = Modifier.padding(14.dp), color = DealsText)
                    }
                }
            }
            item {
                when {
                    state.isLoading -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("helpChatLoading")) {
                        CircularProgressIndicator(modifier = Modifier.height(24.dp).width(24.dp), color = DealsGreen, strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.help_chat_loading), color = DealsMuted)
                    }
                    state.hasError -> Column(Modifier.testTag("helpChatError")) {
                        Text(stringResource(R.string.help_chat_error), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = onRetry, modifier = Modifier.testTag("helpChatRetry")) { Text(stringResource(R.string.help_chat_retry)) }
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Bottom) {
            OutlinedTextField(value = draft, onValueChange = { draft = it }, modifier = Modifier.weight(1f).testTag("helpChatInput"), placeholder = { Text(stringResource(R.string.help_chat_input)) }, maxLines = 4, enabled = !state.isLoading, shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.width(8.dp))
            Button(onClick = { onSend(draft.trim(), null); draft = "" }, enabled = draft.isNotBlank() && !state.isLoading, modifier = Modifier.height(56.dp).testTag("helpChatSend")) {
                Text(stringResource(R.string.chat_send))
            }
        }
    }
}
