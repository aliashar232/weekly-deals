package ca.weeklydeals.app.ui.archive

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
        Text("Archived conversations", style = MaterialTheme.typography.titleLarge)
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state.selected != null) {
            Text(labels[state.selected] ?: "Conversation ${state.selected.takeLast(8)}")
            Text("Read-only local archive. New messages are not added here.")
            TextButton(onClick = onClose) { Text("Back to archive list") }
            if (state.messages.isEmpty()) Text("No messages in this archive.")
            LazyColumn(Modifier.weight(1f)) { items(state.messages, key = { it.id }) { message ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(12.dp)) {
                    Text(if (message.outgoing) "You" else "Contact")
                    Text(message.body)
                    Text(DateFormat.getDateTimeInstance().format(Date(message.sentAt)))
                } }
            } }
        } else {
            if (state.conversations.isEmpty()) Text("No archived conversations.")
            LazyColumn { items(state.conversations, key = { it.id }) { conversation ->
                Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) { Column(Modifier.padding(12.dp)) {
                    Text(labels[conversation.id] ?: "Conversation ${conversation.id.takeLast(8)}")
                    TextButton(onClick = { onOpen(conversation.id) }, modifier = Modifier.testTag("openArchive-${conversation.id}")) { Text("Open read-only") }
                    TextButton(onClick = { pending = conversation.id }, modifier = Modifier.testTag("deleteArchive-${conversation.id}")) { Text("Permanently delete") }
                } }
            } }
        }
    }
    pending?.let { id -> AlertDialog(onDismissRequest = { pending = null }, title = { Text("Permanently delete this archive?") },
        text = { Text("This deletes this device's archived conversation and its local messages. It cannot be undone. Other participants' copies are not deleted.") },
        confirmButton = { TextButton(onClick = { onDelete(id); pending = null }, modifier = Modifier.testTag("confirmDeleteArchive")) { Text("Delete permanently") } },
        dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } }) }
}
