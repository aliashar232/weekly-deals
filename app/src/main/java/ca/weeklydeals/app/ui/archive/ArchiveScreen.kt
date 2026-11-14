package ca.weeklydeals.app.ui.archive

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
fun ArchiveScreen(state: ArchiveUiState, labels: Map<String, String>, onOpen: (String) -> Unit,
    onClose: () -> Unit, onDelete: (String) -> Unit, modifier: Modifier = Modifier) {
    var pending by remember { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxSize().padding(16.dp)) {
        Text(stringResource(R.string.hidden_archived_conversations_8e80), style = MaterialTheme.typography.titleLarge)
        state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
        if (state.selected != null) {
            Text(labels[state.selected] ?: stringResource(R.string.hidden_conversation_number, state.selected.takeLast(8)))
            Text(stringResource(R.string.hidden_read_only_local_archive_new_messages_are_89ea))
            TextButton(onClick = onClose) { Text(stringResource(R.string.hidden_back_to_archive_list_cd2c)) }
            if (state.messages.isEmpty()) Text(stringResource(R.string.hidden_no_messages_in_this_archive_9cb0))
            LazyColumn(Modifier.weight(1f)) { items(state.messages, key = { it.id }) { message ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(12.dp)) {
                    Text(if (message.outgoing) stringResource(R.string.hidden_you_905c) else stringResource(R.string.hidden_contact_b374))
                    if (message.body.startsWith(ca.weeklydeals.app.data.voice.VoiceEnvelope.PREFIX)) ca.weeklydeals.app.ui.voice.VoiceMessageCard(message.body)
                    else Text(message.body)
                    Text(DateFormat.getDateTimeInstance().format(Date(message.sentAt)))
                } }
            } }
        } else {
            if (state.conversations.isEmpty()) Text(stringResource(R.string.hidden_no_archived_conversations_7048))
            LazyColumn { items(state.conversations, key = { it.id }) { conversation ->
                Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) { Column(Modifier.padding(12.dp)) {
                    Text(labels[conversation.id] ?: stringResource(R.string.hidden_conversation_number, conversation.id.takeLast(8)))
                    TextButton(onClick = { onOpen(conversation.id) }, modifier = Modifier.testTag("openArchive-${conversation.id}")) { Text(stringResource(R.string.hidden_open_read_only_1e05)) }
                    TextButton(onClick = { pending = conversation.id }, modifier = Modifier.testTag("deleteArchive-${conversation.id}")) { Text(stringResource(R.string.hidden_permanently_delete_2eea)) }
                } }
            } }
        }
    }
    pending?.let { id -> AlertDialog(onDismissRequest = { pending = null }, title = { Text(stringResource(R.string.hidden_permanently_delete_this_archive_0ddb)) },
        text = { Text(stringResource(R.string.hidden_this_deletes_this_device_s_archived_conversation_4c91)) },
        confirmButton = { TextButton(onClick = { onDelete(id); pending = null }, modifier = Modifier.testTag("confirmDeleteArchive")) { Text(stringResource(R.string.hidden_delete_permanently_e63b)) } },
        dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.hidden_cancel_77df)) } }) }
}
