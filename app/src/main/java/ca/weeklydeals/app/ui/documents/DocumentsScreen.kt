package ca.weeklydeals.app.ui.documents

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.local.entity.DocCategory
import ca.weeklydeals.app.data.remote.DocumentCase
import ca.weeklydeals.app.data.remote.SharedDocument

@Composable
fun DocumentsScreen(state: DocumentsUiState, pendingUri: Uri?, onPick: (Boolean) -> Unit,
    onImport: (Uri, DocCategory, Boolean) -> Unit, onCreateInvite: () -> Unit, onAcceptInvite: (String) -> Unit,
    onRefresh: () -> Unit, onShare: (String, DocumentCase) -> Unit, onRevoke: (String) -> Unit,
    onPreview: (String) -> Unit, onPreviewShared: (SharedDocument) -> Unit, onClosePreview: () -> Unit,
    modifier: Modifier = Modifier) {
    var category by remember { mutableStateOf(DocCategory.OTHER) }
    var sensitive by remember { mutableStateOf(true) }
    var caseId by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var pendingShare by remember { mutableStateOf<String?>(null) }
    val selectedCase = state.cases.firstOrNull { it.id == caseId } ?: state.cases.singleOrNull()
    val resolver = LocalContext.current.applicationContext.contentResolver
    val selectedInfo by produceState("Selected file", pendingUri) {
        value = "Selected file"
        if (pendingUri != null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val name = resolver.query(pendingUri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                } ?: "Selected file"
                "$name · ${resolver.getType(pendingUri) ?: "Unknown type"}"
            }.getOrDefault("Selected file; details unavailable")
        }
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Documents", style = MaterialTheme.typography.titleLarge)
        state.status?.let { Text(it) }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (state.preview != null) {
            DocumentPreviewScreen(state.preview, onClosePreview)
            return@Column
        }
        OutlinedButton(onClick = onRefresh, enabled = !state.busy) { Text("Refresh document connections") }
        if (state.role == Role.ADMIN) {
            Text("Accept the owner's support-case invite. This does not grant access to private documents or notes.")
            OutlinedTextField(code, { code = it }, label = { Text("Support-case invite code") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { onAcceptInvite(code) }, enabled = code.isNotBlank() && !state.busy) { Text("Accept support-case invite") }
            Text("Documents explicitly shared with you", style = MaterialTheme.typography.titleMedium)
            if (state.shared.isEmpty()) Text("No authorized shared documents.")
            state.shared.forEach { document -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                Text(document.fileName); Text("${document.category} · ${document.mimeType}")
                Button(onClick = { onPreviewShared(document) }, enabled = !state.busy) { Text("Open encrypted shared document") }
            } } }
        } else if (state.role != Role.TRUSTED) {
            Text("Files and photos are saved encrypted on this device. Sharing starts off. Maximum file size: 8 MiB.")
            Text("For your privacy, unlock again after choosing a file to finish importing it.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onPick(false) }, enabled = !state.busy, modifier = Modifier.testTag("pickDocument")) { Text("Choose file") }
                Button(onClick = { onPick(true) }, enabled = !state.busy) { Text("Choose photo") }
            }
            if (pendingUri != null) {
                Text(selectedInfo)
                Text("A file is selected. Choose its category and save it to your vault.")
                DocCategory.entries.forEach { value -> FilterChip(selected = category == value,
                    onClick = { category = value }, label = { Text(value.name) }) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Sensitive document", Modifier.weight(1f))
                    Switch(sensitive, { sensitive = it }, modifier = Modifier.testTag("documentSensitive"))
                }
                Button(onClick = { onImport(pendingUri, category, sensitive) }, enabled = !state.busy,
                    modifier = Modifier.testTag("importDocument")) { Text("Save encrypted and private") }
            }
            Text("Authorize an admin through a support case", style = MaterialTheme.typography.titleMedium)
            Button(onClick = onCreateInvite, enabled = !state.busy && state.role == Role.SURVIVOR) { Text("Create admin support-case invite") }
            state.invite?.let { SelectionContainer { Text("Invite code: $it") } }
            state.cases.forEach { case -> FilterChip(selected = selectedCase?.id == case.id, onClick = { caseId = case.id },
                label = { Text("Admin ${case.partnerUid}") }) }
            if (state.cases.isEmpty()) Text("No paired admin yet. Share switches stay disabled until an admin accepts your invite and you refresh.")
            state.documents.forEach { document -> Card(Modifier.fillMaxWidth().testTag("document-${document.id}")) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(document.fileName, style = MaterialTheme.typography.titleMedium)
                    Text("${document.category} · ${document.mimeType} · ${document.sizeBytes} bytes")
                    Text(if (document.sensitive) "Sensitive · encrypted" else "Encrypted")
                    Button(onClick = { onPreview(document.id) }, enabled = !state.busy) { Text("Open document") }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (document.id !in state.verifiedIds) "Local setting; refresh to verify remote access" else if (document.id in state.confirmedShared) "Shared with authorized admin" else "Private — no remote access", Modifier.weight(1f))
                        Switch(document.shared, { enabled -> if (enabled) pendingShare = document.id else onRevoke(document.id) },
                            enabled = !state.busy && state.role == Role.SURVIVOR && (document.shared || selectedCase != null),
                            modifier = Modifier.testTag("shareDocument-${document.id}"))
                    }
                }
            } }
        } else Text("Document sharing is available to the owner and explicitly authorized admins.")
    }
    pendingShare?.let { id -> selectedCase?.let { case -> AlertDialog(onDismissRequest = { pendingShare = null },
        title = { Text("Share this document?") }, text = { Text("Upload an encrypted copy accessible only to you and admin ${case.partnerUid}? Private documents and notes will not be uploaded.") },
        confirmButton = { TextButton(onClick = { onShare(id, case); pendingShare = null }, modifier = Modifier.testTag("confirmShareDocument")) { Text("Share encrypted copy") } },
        dismissButton = { TextButton(onClick = { pendingShare = null }) { Text("Cancel") } }) } }
}
