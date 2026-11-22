package ca.weeklydeals.app.ui.entries

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.remote.*
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

val LocalSharedEntries = staticCompositionLocalOf<SharedEntryStore?> { null }

internal suspend fun confirmed(operation: suspend () -> Unit): Boolean = try {
    withTimeoutOrNull(20_000) { operation(); true } == true
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    false
}

private enum class ShareStep { People, Select, Preview, Remove }

@Composable
fun ShareEntryDialog(store: SharedEntryStore, entry: SharedEntry, onDismiss: () -> Unit, onQuickExit: () -> Unit) {
    key(store, entry) {
        var step by remember { mutableStateOf(ShareStep.People) }
        var people by remember { mutableStateOf(emptyList<EntryRecipient>()) }
        var person by remember { mutableStateOf<EntryRecipient?>(null) }
        var full by remember { mutableStateOf(false) }
        var selected by remember { mutableStateOf(emptySet<Int>()) }
        val sentences = remember(entry.body) { shareableSentences(entry.body) }
        val proposal = remember(entry, full, selected) { if (full) entry else entry.excerpt(sentences, selected) }
        var draft by remember { mutableStateOf<SharedEntry?>(null) }
        var busy by remember { mutableStateOf(true) }
        var failed by remember { mutableStateOf(false) }
        var notice by remember { mutableIntStateOf(0) }
        var reload by remember { mutableIntStateOf(0) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(reload) {
            busy = true
            people = emptyList()
            failed = !confirmed { people = store.recipients(entry.id) }
            busy = false
        }
        val recipient = person
        val title = when (step) {
            ShareStep.People -> stringResource(R.string.manage_entry_sharing)
            ShareStep.Select -> stringResource(R.string.share_select)
            ShareStep.Preview -> stringResource(R.string.share_preview, recipient?.name.orEmpty())
            ShareStep.Remove -> stringResource(R.string.entry_unshare_from, recipient?.name.orEmpty())
        }
        SharingDialog(title, onDismiss, onQuickExit) {
            when {
                busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
                failed -> {
                    Text(stringResource(R.string.share_could_not_verify))
                    Button(onClick = { notice = 0; step = ShareStep.People; reload++ }) { Text(stringResource(R.string.share_check_again)) }
                }
                step == ShareStep.People -> {
                    if (notice != 0) Text(stringResource(notice), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    if (people.isEmpty()) Text(stringResource(R.string.entry_sharing_no_contacts))
                    people.forEach { contact ->
                        OutlinedButton(onClick = {
                            person = contact
                            full = false
                            selected = emptySet()
                            draft = null
                            step = if (contact.shared) ShareStep.Remove else ShareStep.Select
                        }, modifier = Modifier.fillMaxWidth().testTag(if (contact.shared) "unshareEntry" else "chooseEntryRecipient")) {
                            Text(stringResource(if (contact.shared) R.string.entry_unshare_from else R.string.entry_share_with, contact.name))
                        }
                    }
                }
                step == ShareStep.Select -> {
                    Text(stringResource(R.string.share_excerpt_hint))
                    ShareChoice(stringResource(R.string.share_full), full) { full = !full; selected = emptySet() }
                    if (!full) sentences.forEachIndexed { index, sentence ->
                        ShareChoice(sentence, index in selected) {
                            selected = if (index in selected) selected - index else selected + index
                        }
                    }
                    Button(enabled = proposal != null, onClick = { draft = proposal; step = ShareStep.Preview },
                        modifier = Modifier.fillMaxWidth().testTag("previewEntrySharing")) { Text(stringResource(R.string.share_review)) }
                    TextButton(onClick = { step = ShareStep.People }) { Text(stringResource(R.string.share_back)) }
                }
                recipient != null -> {
                    val removing = step == ShareStep.Remove
                    if (removing) Text(stringResource(R.string.entry_unshare_explanation))
                    else {
                        Text(stringResource(R.string.share_preview_hint))
                        draft?.let { EntryPreview(it) }
                    }
                    Button(onClick = {
                        val frozen = draft
                        if (!removing && frozen == null) return@Button
                        busy = true
                        scope.launch {
                            val ok = confirmed {
                                if (removing) store.unshare(recipient.conversationId, entry.id)
                                else store.share(recipient.conversationId, checkNotNull(frozen))
                            }
                            if (ok) {
                                people = people.map { if (it == recipient) it.copy(shared = !removing) else it }
                                    .filter { it.shared || it.paired }
                                notice = if (removing) R.string.share_removed else R.string.share_confirmed
                            }
                            failed = !ok
                            step = ShareStep.People
                            draft = null
                            busy = false
                        }
                    }, modifier = Modifier.fillMaxWidth().testTag("confirmEntrySharing")) {
                        Text(stringResource(if (removing) R.string.entry_unshare else R.string.entry_share))
                    }
                    TextButton(onClick = { step = if (removing) ShareStep.People else ShareStep.Select }) { Text(stringResource(R.string.share_back)) }
                }
            }
        }
    }
}

@Composable
internal fun VerifiedTime(time: Long) {
    val label = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(time))
    Text(stringResource(R.string.share_verified, label), style = MaterialTheme.typography.labelMedium)
}

@Composable
fun ReceivedEntries(conversationId: String, ownerUid: String) {
    val store = LocalSharedEntries.current ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    key(store, conversationId, ownerUid) {
        var entries by remember { mutableStateOf<List<SharedEntry>?>(null) }
        var removed by remember { mutableIntStateOf(0) }
        var verified by remember { mutableLongStateOf(0) }
        var retry by remember { mutableIntStateOf(0) }
        LaunchedEffect(lifecycle, retry) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var previous: Set<String>? = null
                try {
                    store.observe(conversationId, ownerUid).collect { snapshot ->
                        entries = snapshot
                        if (snapshot != null) {
                            val ids = snapshot.map { it.id }.toSet()
                            previous?.let { before -> if (before != ids) removed = (before - ids).size }
                            previous = ids
                            verified = System.currentTimeMillis()
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    entries = null
                } finally {
                    entries = null
                    removed = 0
                    verified = 0
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("receivedEntries")) {
            Text(stringResource(R.string.received_entries), style = MaterialTheme.typography.titleMedium)
            val visible = entries
            if (visible == null) {
                Text(stringResource(R.string.received_entries_unavailable))
                TextButton(onClick = { retry++ }) { Text(stringResource(R.string.share_check_again)) }
            } else {
                if (removed > 0) Text(pluralStringResource(R.plurals.share_lost, removed, removed),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("accessRemoved"))
                VerifiedTime(verified)
                if (visible.isEmpty()) Text(stringResource(R.string.received_entries_empty))
                for (entry in visible) {
                    Text(stringResource(if (entry.isExcerpt) R.string.share_excerpt else if (entry.type == ca.weeklydeals.app.data.local.entity.NoteType.NOTE)
                        R.string.hjc_note_badge else R.string.hjc_incident_badge), style = MaterialTheme.typography.labelMedium)
                    EntryPreview(entry)
                }
            }
        }
    }
}
