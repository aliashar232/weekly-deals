package ca.weeklydeals.app.ui.entries

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.data.remote.PairedPlan
import ca.weeklydeals.app.data.remote.PairedPlans
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@Composable
internal fun PlanPanel(store: PairedPlans, pair: String, owner: Boolean) {
    var plan by remember(pair) { mutableStateOf<PairedPlan?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(store, pair, retry) {
        plan = null
        store.observe(pair).catch { failed = true; emit(null) }.collect { plan = it }
    }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Our shared plan", style = MaterialTheme.typography.titleMedium)
            if (failed || plan == null) {
                Text(if (failed) "Couldn’t confirm this plan." else "Checking for a shared plan…")
                TextButton(onClick = { failed = false; retry++ }) { Text("Check again") }
            }
            plan?.let { current ->
                var draft by remember(current.revision) { mutableStateOf(current.text) }
                fun change(action: String) {
                    if (busy) return
                    busy = true
                    scope.launch {
                        failed = !confirmed { store.change(pair, current, action, draft) }
                        busy = false
                    }
                }
                if (current.text.isNotEmpty()) {
                    Text("Agreed wording", style = MaterialTheme.typography.labelLarge)
                    Text(current.text)
                }
                if (current.suggestion.isNotEmpty()) {
                    Text("Suggested wording", style = MaterialTheme.typography.labelLarge)
                    Text(current.suggestion)
                    if (owner) {
                        Button(enabled = !busy, onClick = { change("accept") }) { Text("Accept change") }
                        TextButton(enabled = !busy, onClick = { change("decline") }) { Text("Keep original") }
                    } else Text("Waiting for the owner to decide.")
                } else if (owner || current.revision > 0) {
                    OutlinedTextField(draft, { if (it.length <= 480) draft = it },
                        label = { Text(if (owner) "Plan to share with this contact" else "Your suggested change") })
                    Button(enabled = !busy && draft.isNotBlank() && draft.trim() != current.text,
                        onClick = { change(if (owner) "write" else "suggest") }) { Text(if (owner) "Save shared plan" else "Suggest change") }
                } else Text("No plan has been shared yet.")
            }
        }
    }
}
