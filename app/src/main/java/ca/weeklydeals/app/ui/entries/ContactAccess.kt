package ca.weeklydeals.app.ui.entries

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.remote.*
import kotlinx.coroutines.launch

@Composable
fun SharingTools(onQuickExit: () -> Unit) {
    val store = LocalSharedEntries.current
    var overview by remember { mutableStateOf(false) }
    var practice by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (store != null) {
            HelpRequestPicker(store, onQuickExit)
            HelpRequestPicker(store, onQuickExit, plan = true)
            CompareAccess(store, onQuickExit)
            OfflineNotes(onQuickExit)
        }
        if (store != null) OutlinedButton(onClick = { overview = true }, modifier = Modifier.fillMaxWidth().testTag("openContactAccess")) {
            Text(stringResource(R.string.share_access_title))
        }
        TextButton(onClick = { practice = true }, modifier = Modifier.testTag("openSharingPractice")) {
            Text(stringResource(R.string.share_practice))
        }
    }
    if (overview && store != null) ContactAccess(store, { overview = false }, onQuickExit)
    if (practice) SharingPractice({ practice = false }, onQuickExit)
}

@Composable
private fun ContactAccess(store: SharedEntryStore, dismiss: () -> Unit, quickExit: () -> Unit) {
    var contact by remember { mutableStateOf<AccessContact?>(null) }
    var contacts by remember { mutableStateOf(emptyList<AccessContact>()) }
    var entries by remember { mutableStateOf(emptyList<AccessEntry>()) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var pending by remember { mutableStateOf(emptyList<AccessEntry>()) }
    var load by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var acknowledged by remember { mutableStateOf(false) }
    var verified by remember { mutableLongStateOf(0L) }
    val scope = rememberCoroutineScope()
    val person = contact
    LaunchedEffect(store, person, load) {
        busy = true
        failed = false
        entries = emptyList()
        selected = emptySet()
        pending = emptyList()
        verified = 0
        failed = !confirmed {
            if (person == null) contacts = store.accessContacts()
            else entries = store.accessEntries(person.conversationId)
            verified = System.currentTimeMillis()
        }
        busy = false
    }
    SharingDialog(person?.name ?: stringResource(R.string.share_access_title), dismiss, quickExit) {
        when {
            busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
            failed -> {
                Text(stringResource(R.string.share_could_not_verify))
                Button(onClick = { busy = true; load++ }) { Text(stringResource(R.string.share_check_again)) }
            }
            person == null -> {
                if (contacts.isEmpty()) Text(stringResource(R.string.entry_sharing_no_contacts))
                contacts.forEach {
                    OutlinedButton(onClick = { busy = true; acknowledged = false; contact = it }, modifier = Modifier.fillMaxWidth()) {
                        Text(it.name)
                    }
                }
            }
            pending.isNotEmpty() -> {
                Text(pluralStringResource(R.plurals.share_confirm_remove, pending.size, pending.size, person.name))
                Text(stringResource(R.string.entry_unshare_explanation))
                Button(onClick = {
                    val reviewed = pending
                    busy = true
                    scope.launch {
                        val ok = confirmed { store.unshareSelected(person.conversationId, reviewed) }
                        pending = emptyList()
                        selected = emptySet()
                        acknowledged = ok
                        if (ok) load++ else { entries = emptyList(); failed = true; busy = false }
                    }
                }, modifier = Modifier.testTag("confirmRemoveSelection")) { Text(stringResource(R.string.share_remove_access)) }
                TextButton(onClick = { pending = emptyList() }) { Text(stringResource(android.R.string.cancel)) }
            }
            else -> {
                if (acknowledged) Text(stringResource(R.string.share_removed))
                VerifiedTime(verified)
                if (entries.isEmpty()) Text(stringResource(R.string.share_contact_empty))
                entries.forEachIndexed { index, row ->
                    val label = row.entry?.let { it.title.ifBlank { it.body } }
                        ?: stringResource(R.string.share_unreadable, index + 1)
                    val checked = row.id in selected
                    ShareChoice(label, checked, enabled = checked || selected.size < SharedEntryStore.MAX_REVOKE_SELECTION) {
                        selected = if (checked) selected - row.id else selected + row.id
                    }
                }
                if (selected.isNotEmpty()) Button(onClick = { pending = entries.filter { it.id in selected } },
                    modifier = Modifier.testTag("removeSelection")) {
                    Text(pluralStringResource(R.plurals.share_remove_n, selected.size, selected.size))
                }
                TextButton(onClick = { busy = true; acknowledged = false; load++ }) { Text(stringResource(R.string.share_check_again)) }
            }
        }
        if (person != null && !busy && pending.isEmpty()) TextButton(onClick = { busy = true; contact = null }) {
            Text(stringResource(R.string.share_all_people))
        }
    }
}
