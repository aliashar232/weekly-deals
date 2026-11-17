package ca.weeklydeals.app.ui.entries

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.remote.EntryRecipient
import ca.weeklydeals.app.data.remote.SharedEntry
import ca.weeklydeals.app.data.remote.SharedEntryStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

val LocalSharedEntries = staticCompositionLocalOf<SharedEntryStore?> { null }

@Composable
fun ShareEntryDialog(store: SharedEntryStore, entry: SharedEntry, onDismiss: () -> Unit) {
    var recipients by remember(entry.id) { mutableStateOf<List<EntryRecipient>>(emptyList()) }
    var pending by remember(entry.id) { mutableStateOf<EntryRecipient?>(null) }
    var busy by remember(entry.id) { mutableStateOf(true) }
    var failed by remember(entry.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    suspend fun refresh() {
        recipients = store.recipients(entry.id)
    }
    LaunchedEffect(store, entry.id) {
        try {
            failed = withTimeoutOrNull(15_000) { refresh(); false } ?: true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            busy = false
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.manage_entry_sharing)) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.entry_sharing_explanation))
                if (busy) Text(stringResource(R.string.entry_sharing_loading))
                if (failed) Text(stringResource(R.string.entry_sharing_failed), color = MaterialTheme.colorScheme.error)
                if (!failed && !busy && recipients.isEmpty()) Text(stringResource(R.string.entry_sharing_no_contacts))
                recipients.forEach { recipient ->
                    TextButton(
                        enabled = !busy && (recipient.paired || recipient.shared),
                        onClick = { pending = recipient },
                        modifier = Modifier.testTag(if (recipient.shared) "unshareEntry" else "chooseEntryRecipient"),
                    ) {
                        Text(stringResource(
                            if (recipient.shared) R.string.entry_unshare_from else R.string.entry_share_with,
                            recipient.name,
                        ))
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
    )
    pending?.let { recipient ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(
                if (recipient.shared) R.string.entry_unshare_from else R.string.entry_share_with, recipient.name,
            )) },
            text = { Text(stringResource(
                if (recipient.shared) R.string.entry_unshare_explanation else R.string.entry_sharing_explanation,
            )) },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(android.R.string.cancel)) } },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    busy = true
                    failed = false
                    scope.launch {
                        try {
                            failed = withTimeoutOrNull(15_000) {
                                if (recipient.shared) store.unshare(recipient.conversationId, entry.id)
                                else store.share(recipient.conversationId, entry)
                                refresh()
                                false
                            } ?: true
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            busy = false
                        }
                    }
                }, modifier = Modifier.testTag("confirmEntrySharing")) {
                    Text(stringResource(if (recipient.shared) R.string.entry_unshare else R.string.entry_share))
                }
            },
        )
    }
}

@Composable
fun ReceivedEntries(conversationId: String, ownerUid: String) {
    val store = LocalSharedEntries.current ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var entries by remember(conversationId, ownerUid) { mutableStateOf<List<SharedEntry>?>(null) }
    LaunchedEffect(lifecycle, store, conversationId, ownerUid) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                store.observe(conversationId, ownerUid).collect { entries = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                entries = null
            } finally {
                entries = null
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("receivedEntries")) {
        Text(stringResource(R.string.received_entries), style = MaterialTheme.typography.titleMedium)
        val visible = entries
        when {
            visible == null -> Text(stringResource(R.string.received_entries_unavailable))
            visible.isEmpty() -> Text(stringResource(R.string.received_entries_empty))
            else -> visible.forEach { entry ->
                Text(stringResource(if (entry.type == NoteType.NOTE) R.string.hjc_note_badge else R.string.hjc_incident_badge),
                    style = MaterialTheme.typography.labelMedium)
                if (entry.title.isNotBlank()) Text(entry.title, style = MaterialTheme.typography.titleSmall)
                Text(entry.body)
            }
        }
    }
}
