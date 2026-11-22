package ca.weeklydeals.app.ui.entries

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import ca.weeklydeals.app.data.remote.*
import ca.weeklydeals.app.ui.components.*
import kotlinx.coroutines.launch

val LocalHandoff = staticCompositionLocalOf<OfflineHandoff?> { null }

@Composable
internal fun EnableOffline(pair: String, label: String) {
    val store = LocalHandoff.current ?: return
    val scope = rememberCoroutineScope()
    var message by remember(pair) { mutableStateOf("") }
    TextButton(onClick = { scope.launch {
        message = if (confirmed { store.enable(pair, label) }) "Ready on this device. Enable on both phones before going offline."
            else "Couldn’t verify the pairing. Connect and try again."
    } }) { Text("Prepare offline notes with this person") }
    if (message.isNotBlank()) Text(message)
}

@Composable
internal fun OfflineNotes(exit: (() -> Unit)?) {
    val store = LocalHandoff.current ?: return
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text("Offline notes") }
    if (!open) return
    var peers by remember { mutableStateOf(emptyList<OfflinePeer>()) }
    var saved by remember { mutableStateOf(emptyMap<String,String>()) }
    var chosen by remember { mutableStateOf<OfflinePeer?>(null) }
    var draft by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var received by remember { mutableStateOf<ReceivedOffline?>(null) }
    var message by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(revision) {
        if (!confirmed { peers = store.peers(); saved = store.saved() }) message = "Couldn’t open offline notes."
    }
    fun act(action: suspend () -> Unit) {
        scope.launch { message = ""; if (!confirmed(action)) message = "Couldn’t complete this handoff. Check the pairing and code." }
    }
    SharingDialog("Offline notes", { open = false }, exit) {
        Text("Prepare each device while online. Offline codes use the last verified keys. A saved copy belongs to the recipient.")
        if (peers.isEmpty()) Text("Open a paired contact while online and choose Prepare offline notes.")
        for (peer in peers) {
            FilterChip(chosen == peer, { chosen = peer; code = ""; draft = "" }, { Text(peer.label) })
        }
        chosen?.let { peer ->
            OutlinedTextField(draft, { if (it.toByteArray().size <= 320) { draft = it; code = "" } }, label = { Text("Short note") })
            Button(enabled = draft.isNotBlank(), onClick = { act { code = store.encode(peer, draft) } }) { Text("Show code for " + peer.label) }
            if (code.isNotEmpty()) CodeImage(code, "Encrypted note for selected contact")
            TextButton(onClick = { act { store.forget(peer); chosen = null; code = ""; revision++ } }) { Text("Forget offline pairing on this device") }
        }
        ScanButton("Scan a note") { scanned -> received = null; act { received = store.read(scanned) } }
        received?.let { note ->
            Text(note.text)
            Button(onClick = { act { store.save(note); received = null; revision++; message = "Copy saved on this device." } }) { Text("Save this copy") }
            TextButton(onClick = { received = null }) { Text("Discard") }
        }
        if (message.isNotEmpty()) Text(message)
        if (saved.isNotEmpty()) Text("Saved copies", style = MaterialTheme.typography.titleMedium)
        saved.forEach { (id, text) ->
            Text(text)
            TextButton(onClick = { act { store.remove(id); revision++ } }) { Text("Delete saved copy") }
        }
    }
}
