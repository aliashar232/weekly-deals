package ca.weeklydeals.app.ui.preparation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges

/** Server-confirmed views only; Firestore uses the app's memory-only cache. */
@Composable
fun MedicalAlertsScreen(firestore: FirebaseFirestore?, viewerUid: String?, admin: Boolean, onBack: () -> Unit) {
    var alerts by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    DisposableEffect(firestore, viewerUid, admin) {
        val query = if (admin) firestore?.collection("alerts")?.whereEqualTo("status", "active")
            else viewerUid?.let { firestore?.collection("alerts")?.whereArrayContains("recipientUids", it) }
        val listener = query?.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, failure ->
            loading = false
            if (failure != null || snapshot == null || snapshot.metadata.isFromCache) {
                alerts = emptyList(); selected = null
                error = "Connect and verify your account to view active alert information."
            } else {
                error = null
                alerts = snapshot.documents.filter { it.getString("status") == "active" }
                    .map { it.id to it.getString("survivorUid").orEmpty().take(8) }
                if (alerts.none { it.first == selected }) selected = null
            }
        }
        if (query == null) { loading = false; error = "Alert information is unavailable. Check Firebase setup and sign-in." }
        onDispose { listener?.remove(); alerts = emptyList(); selected = null }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("Back") }
        Text("Active alert medical information", style = MaterialTheme.typography.titleLarge)
        Text("Only information explicitly attached by the sender is available. Access ends when the alert resolves.")
        if (loading) CircularProgressIndicator()
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (!loading && error == null && alerts.isEmpty()) Text("No active alerts available.")
        alerts.forEach { (id, survivor) ->
            OutlinedButton(onClick = { selected = id }) { Text("Open alert from $survivor") }
        }
        selected?.let { id -> key(id) { MedicalAlertDetails(firestore!!, id) } }
    }
}

@Composable
private fun MedicalAlertDetails(firestore: FirebaseFirestore, id: String) {
    var active by remember { mutableStateOf(false) }
    var fields by remember { mutableStateOf<Map<String, String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(firestore, id) {
        val parent = firestore.collection("alerts").document(id)
        val statusListener = parent.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, failure ->
            active = failure == null && snapshot != null && !snapshot.metadata.isFromCache && snapshot.getString("status") == "active"
            if (!active) { fields = null; error = "This alert is inactive or cannot be verified online." }
        }
        val medicalListener = parent.collection("medical").document("info").addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, failure ->
            fields = null
            error = when {
                failure != null -> "Medical information is unavailable or you no longer have permission."
                snapshot == null || snapshot.metadata.isFromCache -> "Connect to verify medical access."
                !snapshot.exists() -> "No medical information was attached to this alert."
                else -> {
                    fields = listOf("allergies", "conditions", "medications", "notes").mapNotNull { key ->
                        snapshot.getString(key)?.let { key to it }
                    }.toMap()
                    null
                }
            }
        }
        onDispose { statusListener.remove(); medicalListener.remove(); fields = null; active = false }
    }
    if (active) fields?.forEach { (key, value) ->
        Text(key.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleMedium)
        Text(value)
    }
    error?.let { Text(it) }
}
