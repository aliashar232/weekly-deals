package ca.weeklydeals.app.ui.cover

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import ca.weeklydeals.app.ui.components.*
import ca.weeklydeals.app.ui.entries.confirmed
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@Composable
internal fun SharedReceipt(quantities: IntArray) {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = !open }) { Text("Split a live receipt") }
    if (!open) return
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var alias by rememberSaveable { mutableStateOf("") }
    var id by rememberSaveable { mutableStateOf("") }
    var view by remember(id) { mutableStateOf<ReceiptView?>(null) }
    var client by remember { mutableStateOf<ReceiptRoom?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var showCode by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) { if (!confirmed { client = ReceiptRoom.connect(context) }) message = "Guest rooms are unavailable." }
    val room = client
    LaunchedEffect(room, id, retry) {
        view = null
        if (room != null && id.isNotEmpty()) room.observe(id).catch { message = "Room expired or unavailable."; emit(null) }.collect { view = it }
    }
    LaunchedEffect(view?.ends) {
        val end = view?.ends ?: return@LaunchedEffect
        delay((end - System.currentTimeMillis()).coerceAtLeast(0))
        id = ""; message = "Room expired."
    }
    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            message = ""
            if (!confirmed(block)) message = "Couldn’t confirm this action. Check your connection or the current claims."
            busy = false
        }
    }
    if (message.isNotEmpty()) {
        Text(message)
        TextButton(onClick = { message = ""; retry++ }) { Text("Reconnect") }
    }
    if (id.isEmpty()) {
        OutlinedTextField(alias, { alias = it.take(24) }, label = { Text("Your grocery nickname") }, singleLine = true)
        Text("Use a nickname for this two-hour room. Anyone with its QR can join.")
        Button(enabled = room != null && !busy && alias.isNotBlank() && quantities.any { it > 0 }, onClick = {
            act { id = requireNotNull(room).enter(alias, null, quantities); showCode = true }
        }) { Text("Start room with this basket") }
        if (alias.isNotBlank() && room != null && !busy) ScanButton("Scan a receipt room") { code ->
            act { id = room.enter(alias, code, quantities); showCode = false }
        }
    } else {
        TextButton(onClick = { showCode = !showCode }) { Text(if (showCode) "Hide invitation" else "Show invitation QR") }
        if (showCode) CodeImage("WDR1:$id", "Temporary grocery room invitation")
        val current = view
        if (current == null || room == null) Text("Waiting for confirmed receipt…") else {
            val me = room.uid
            current.lines.forEach { line ->
                Text(line.name + " · " + money(line.cents), style = MaterialTheme.typography.titleSmall)
                Text(if (line.people.isEmpty()) "Unclaimed" else line.people.joinToString { current.members[it] ?: "Guest" })
                val actions = when {
                    me in line.people -> listOf("release" to "Release my share")
                    line.people.isEmpty() -> listOf("solo" to "Claim item", "split" to "Start split")
                    line.mode == "split" -> listOf("split" to "Join split")
                    else -> emptyList()
                }
                actions.forEach { (action, label) -> TextButton(enabled = !busy, onClick = {
                    act { room.claim(id, line.id, action) }
                }) { Text(label) } }
            }
            current.members.forEach { (uid, nickname) ->
                val total = current.lines.sumOf { splitCents(it.cents, it.people)[uid] ?: 0 }
                Text(nickname + " · " + money(total))
            }
            Text("Unclaimed · " + money(current.lines.filter { it.people.isEmpty() }.sumOf { it.cents }))
        }
        TextButton(onClick = { id = ""; message = "" }) { Text("Close room on this phone") }
    }
}
