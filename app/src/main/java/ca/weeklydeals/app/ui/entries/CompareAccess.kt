package ca.weeklydeals.app.ui.entries

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.data.remote.*

@Composable
internal fun CompareAccess(store: SharedEntryStore, exit: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("Compare contact access") }
    if (!open) return
    var people by remember { mutableStateOf(emptyList<AccessContact>()) }
    var selected by remember { mutableStateOf(emptyList<AccessContact>()) }
    var rows by remember { mutableStateOf<Map<String,List<SharedEntryStore.Visibility>>>(emptyMap()) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var retry by remember { mutableIntStateOf(0) }
    var checked by remember { mutableLongStateOf(0) }
    LaunchedEffect(selected, retry) {
        rows = emptyMap()
        busy = true
        failed = !confirmed {
            people = store.accessContacts().filter { it.paired }
            check(selected.all { s -> people.any { it.conversationId == s.conversationId } })
            rows = selected.associate { it.conversationId to store.visibility(it) }
            checked = System.currentTimeMillis()
        }
        busy = false
    }
    SharingDialog("Who can see this?", { open = false }, exit) {
        Text("Choose up to two people to compare journal, document and shared-plan access.")
        people.forEach { p ->
            ShareChoice(p.name, p in selected, p in selected || selected.size < 2) {
                selected = if (p in selected) selected - p else selected + p
            }
        }
        when {
            busy -> CircularProgressIndicator()
            failed -> Text("Access could not be verified.")
            people.isEmpty() -> Text("Pair a trusted contact first.")
            selected.isNotEmpty() -> {
                Text("Checked " + java.text.DateFormat.getTimeInstance().format(java.util.Date(checked)))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    selected.forEach { person ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(person.name, style = MaterialTheme.typography.titleSmall)
                            val access = rows[person.conversationId].orEmpty()
                            if (access.isEmpty()) Text("Nothing shared here.")
                            access.forEach { Text(it.label); Text(it.reason, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
        TextButton(onClick = { retry++ }) { Text("Check again") }
    }
}
