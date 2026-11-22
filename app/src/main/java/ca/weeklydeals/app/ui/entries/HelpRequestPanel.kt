package ca.weeklydeals.app.ui.entries

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.data.remote.*
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@Composable
internal fun HelpRequestPicker(store: SharedEntryStore, quickExit: () -> Unit, plan: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(if (plan) "Plan with a contact" else "Ask for help") }
    if (!open) return
    var people by remember { mutableStateOf<List<AccessContact>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableStateOf<AccessContact?>(null) }
    LaunchedEffect(retry) {
        failed = false
        failed = !confirmed { people = store.accessContacts().filter { it.paired } }
    }
    SharingDialog(chosen?.name ?: "Choose a trusted contact", { open = false }, quickExit) {
        val person = chosen
        when {
            person != null -> key(person.conversationId) {
                if (plan) PlanPanel(store.plans, person.conversationId, true)
                else HelpRequestPanel(store.helpRequests, person.conversationId, true)
                EnableOffline(person.conversationId, person.name)
                TextButton(onClick = { chosen = null }) { Text("Choose another contact") }
            }
            failed -> TextButton(onClick = { retry++ }) { Text("Couldn’t load contacts. Retry") }
            people == null -> CircularProgressIndicator()
            people?.isEmpty() == true -> Text("Pair with a trusted contact first.")
            else -> people.orEmpty().forEach { contact ->
                OutlinedButton(onClick = { chosen = contact }) { Text(contact.name) }
            }
        }
    }
}

@Composable
internal fun HelpRequestPanel(store: HelpRequests, pair: String, owner: Boolean) {
    var snapshot by remember(store, pair) { mutableStateOf(HelpSnapshot(false)) }
    var retry by remember { mutableIntStateOf(0) }
    var failure by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(store, pair, retry) {
        snapshot = HelpSnapshot(false)
        store.observe(pair).catch {
            failure = true
            emit(HelpSnapshot(false))
        }.collect { snapshot = it }
    }
    fun act(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            failure = !confirmed(operation)
            busy = false
        }
    }
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Help request", style = MaterialTheme.typography.titleMedium)
            val request = snapshot.request
            if (!snapshot.verified || failure) {
                Text(if (failure) "Couldn’t confirm the request. Check your connection." else "Waiting to verify the request…")
                TextButton(onClick = { failure = false; retry++ }) { Text("Check again") }
            }
            if (snapshot.verified) {
                if (request != null) {
                    Text(request.text)
                    Text(when (request.status) {
                        "pending" -> "Waiting for a reply"
                        "accepted" -> "Accepted"
                        "declined" -> "Unavailable"
                        else -> "Cancelled"
                    }, style = MaterialTheme.typography.labelLarge)
                }
                if (request?.status == "pending") {
                    val actions = if (owner) listOf("cancelled" to "Cancel request")
                        else listOf("accepted" to "I can help", "declined" to "I’m unavailable")
                    for ((status, label) in actions) OutlinedButton(enabled = !busy, onClick = {
                        act { store.respond(pair, request.id, status) }
                    }) { Text(label) }
                } else if (owner) {
                    OutlinedTextField(message, { if (it.length <= 240) message = it }, label = { Text("What help would you like?") })
                    Text("Visible inside this contact’s dashboard. They’ll see it when they open the app.")
                    Button(enabled = !busy && message.isNotBlank(), onClick = {
                        val draft = message
                        act { store.send(pair, draft); message = "" }
                    }) { Text("Send request") }
                } else if (request == null) Text("No current request.")
            }
        }
    }
}
