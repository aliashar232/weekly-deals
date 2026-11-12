package ca.weeklydeals.app.ui.alerts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.data.repository.ContactRepository
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import java.text.DateFormat
import java.util.Date

data class AlertReceipt(val uid: String, val name: String, val at: Long)
data class AlertReceipts(val id: String, val created: Long, val receipts: List<AlertReceipt>)

/** Composed only inside the unlocked hidden dashboard; no names or times go to the cover. */
@Composable
fun AlertReceiptsScreen(firestore: FirebaseFirestore?, uid: String?, contacts: ContactRepository?, modifier: Modifier = Modifier) {
    var alerts by remember { mutableStateOf(emptyList<AlertReceipts>()) }
    var names by remember { mutableStateOf(emptyMap<String, String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(contacts) {
        contacts?.observeAll()?.collect { rows -> names = rows.mapNotNull { row -> row.pairedUid?.let { it to row.name } }.toMap() }
    }
    DisposableEffect(firestore, uid) {
        val listener = if (firestore != null && uid != null) firestore.collection("alerts").whereEqualTo("survivorUid", uid)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, failure ->
                loading = false
                alerts = emptyList()
                if (failure != null || snapshot == null || snapshot.metadata.isFromCache) error = "Connect to verify alert acknowledgments."
                else {
                    error = null
                    alerts = snapshot.documents.map { doc ->
                        val details = doc.get("acknowledgementDetails") as? Map<*, *> ?: emptyMap<Any, Any>()
                        val times = doc.get("acknowledgements") as? Map<*, *> ?: emptyMap<Any, Any>()
                        val receipts = times.mapNotNull { (key, value) ->
                            val recipient = key as? String ?: return@mapNotNull null
                            val at = (value as? Timestamp)?.toDate()?.time ?: return@mapNotNull null
                            val detail = details[recipient] as? Map<*, *>
                            AlertReceipt(recipient, detail?.get("name") as? String ?: "Trusted contact", at)
                        }.sortedBy { it.at }
                        AlertReceipts(doc.id, doc.getTimestamp("createdAt")?.toDate()?.time ?: 0L, receipts)
                    }.sortedByDescending { it.created }.take(30)
                }
            } else null
        if (listener == null) { loading = false; error = "Alert acknowledgments are unavailable. Check sign-in and Firebase setup." }
        onDispose { listener?.remove(); alerts = emptyList(); names = emptyMap() }
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Alert acknowledgments", style = MaterialTheme.typography.headlineSmall)
        Text("A contact appears here only after explicitly acknowledging your alert. This is not an automatic read receipt.")
        if (loading) CircularProgressIndicator()
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (!loading && error == null && alerts.isEmpty()) Text("No alerts yet.")
        alerts.forEach { alert ->
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Alert: ${DateFormat.getDateTimeInstance().format(Date(alert.created))}", style = MaterialTheme.typography.titleSmall)
                if (alert.receipts.isEmpty()) Text("No acknowledgments yet.")
                alert.receipts.forEach { receipt -> Text("${names[receipt.uid] ?: receipt.name} acknowledged at ${DateFormat.getDateTimeInstance().format(Date(receipt.at))}") }
            } }
        }
    }
}
