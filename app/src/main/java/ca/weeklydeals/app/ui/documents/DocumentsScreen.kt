package ca.weeklydeals.app.ui.documents

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.res.stringResource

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
import ca.weeklydeals.app.data.remote.DocumentTrustedContact
import ca.weeklydeals.app.data.remote.SharedDocument

@Composable
fun DocumentsScreen(state: DocumentsUiState, pendingUri: Uri?, onPick: (Boolean) -> Unit,
    onImport: (Uri, DocCategory, Boolean) -> Unit, onCreateInvite: () -> Unit, onAcceptInvite: (String) -> Unit,
    onRefresh: () -> Unit, onShare: (String, DocumentCase?, List<DocumentTrustedContact>) -> Unit, onRevoke: (String) -> Unit,
    onPreview: (String) -> Unit, onPreviewShared: (SharedDocument) -> Unit, onClosePreview: () -> Unit,
    modifier: Modifier = Modifier, onSaveRedacted: ((android.graphics.Bitmap) -> Unit)? = null,
    onTakePhoto: (() -> Unit)? = null,
    /** Deletes a document after the survivor confirms (#117); null hides the Delete button. */
    onDelete: ((String) -> Unit)? = null) {
    var category by remember { mutableStateOf(DocCategory.OTHER) }
    var sensitive by remember { mutableStateOf(true) }
    var caseId by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var pendingShare by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var adminOff by remember { mutableStateOf(false) }
    var trustedIds by remember { mutableStateOf(emptySet<String>()) }
    val selectedCase = if (adminOff) null else state.cases.firstOrNull { it.id == caseId } ?: state.cases.singleOrNull()
    val selectedTrusted = state.trustedContacts.filter { it.uid in trustedIds }
    val hasRecipient = selectedCase != null || selectedTrusted.isNotEmpty()
    val context = LocalContext.current
    val resolver = context.applicationContext.contentResolver
    // Read here, not in the coroutine below, so they keep the private app's chosen language.
    val selectedFileLabel = stringResource(R.string.hidden_selected_file_0aae)
    val fileDetails = stringResource(R.string.hidden_selected_file_details)
    val unknownType = stringResource(R.string.hidden_unknown_type)
    val detailsUnavailable = stringResource(R.string.hidden_selected_file_details_unavailable_bad0)
    val selectedInfo by produceState(selectedFileLabel, pendingUri, selectedFileLabel) {
        value = selectedFileLabel
        if (pendingUri != null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val name = resolver.query(pendingUri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                } ?: selectedFileLabel
                fileDetails.format(name, resolver.getType(pendingUri) ?: unknownType)
            }.getOrDefault(detailsUnavailable)
        }
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.hidden_documents_687c), style = MaterialTheme.typography.titleLarge)
        state.status?.let { Text(it.asString()) }
        state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (state.preview != null) {
            DocumentPreviewScreen(state.preview, onClosePreview, onSaveRedacted.takeIf { state.role == Role.SURVIVOR })
            return@Column
        }
        OutlinedButton(onClick = onRefresh, enabled = !state.busy) { Text(stringResource(R.string.hidden_refresh_document_connections_abc1)) }
        if (state.role == Role.ADMIN) {
            Text(stringResource(R.string.hidden_accept_the_owner_s_support_case_invite_bbc9))
            OutlinedTextField(code, { code = it }, label = { Text(stringResource(R.string.hidden_support_case_invite_code_01cc)) }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { onAcceptInvite(code) }, enabled = code.isNotBlank() && !state.busy) { Text(stringResource(R.string.hidden_accept_support_case_invite_680a)) }
            SharedWithMe(state, onPreviewShared)
        } else if (state.role == Role.TRUSTED) {
            SharedWithMe(state, onPreviewShared)
        } else {
            Text(stringResource(R.string.hidden_files_and_photos_are_saved_encrypted_on_b6fe))
            Text(stringResource(R.string.hidden_for_your_privacy_unlock_again_after_choosing_2b6a))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onPick(false) }, enabled = !state.busy, modifier = Modifier.testTag("pickDocument")) { Text(stringResource(R.string.hidden_choose_file_eb7e)) }
                Button(onClick = { onPick(true) }, enabled = !state.busy) { Text(stringResource(R.string.hidden_choose_photo_4a7e)) }
                if (onTakePhoto != null) {
                    Button(onClick = onTakePhoto, enabled = !state.busy, modifier = Modifier.testTag("takePhoto")) { Text(stringResource(R.string.capture_take_photo)) }
                }
            }
            if (pendingUri != null) {
                Text(selectedInfo)
                Text(stringResource(R.string.hidden_a_file_is_selected_choose_its_category_edf0))
                FilterChip(selected = true, onClick = {}, enabled = !state.busy,
                    modifier = Modifier.testTag("privateDocumentImport"),
                    label = { Text(stringResource(R.string.hidden_private_no_remote_access_dc0e)) })
                Text(stringResource(R.string.hidden_sharing_is_off_save_on_this_device_89de))
                DocCategory.entries.forEach { value -> FilterChip(selected = category == value,
                    onClick = { category = value }, label = { Text(stringResource(value.labelRes())) }) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.hidden_sensitive_document_2ba5), Modifier.weight(1f))
                    Switch(sensitive, { sensitive = it }, modifier = Modifier.testTag("documentSensitive"))
                }
                Button(onClick = { onImport(pendingUri, category, sensitive) }, enabled = !state.busy,
                    modifier = Modifier.testTag("importDocument")) { Text(stringResource(R.string.hidden_save_encrypted_and_private_9ef6)) }
            }
            Text(stringResource(R.string.hidden_authorize_an_admin_through_a_support_case_f23f), style = MaterialTheme.typography.titleMedium)
            Button(onClick = onCreateInvite, enabled = !state.busy && state.role == Role.SURVIVOR) { Text(stringResource(R.string.hidden_create_admin_support_case_invite_37f1)) }
            state.invite?.let { SelectionContainer { Text(stringResource(R.string.hidden_invite_code, it)) } }
            state.cases.forEach { case -> FilterChip(selected = selectedCase?.id == case.id, onClick = {
                if (selectedCase?.id == case.id) adminOff = true else { caseId = case.id; adminOff = false } },
                label = { Text(stringResource(R.string.hidden_admin_number, case.partnerUid)) }) }
            if (state.cases.isEmpty()) Text(stringResource(R.string.hidden_no_paired_admin_yet_share_switches_stay_8ff7))
            Text(stringResource(R.string.documents_trusted_heading), style = MaterialTheme.typography.titleMedium)
            if (state.trustedContacts.isEmpty()) Text(stringResource(R.string.documents_no_trusted))
            state.trustedContacts.forEach { contact -> FilterChip(selected = contact.uid in trustedIds,
                onClick = { trustedIds = if (contact.uid in trustedIds) trustedIds - contact.uid else trustedIds + contact.uid },
                modifier = Modifier.testTag("shareTrusted-${contact.uid}"),
                label = { Text(stringResource(R.string.documents_trusted_contact, contact.uid.takeLast(4))) }) }
            state.documents.forEach { document -> Card(Modifier.fillMaxWidth().testTag("document-${document.id}")) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(document.fileName, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.hidden_document_size_description, stringResource(document.category.labelRes()), document.mimeType, document.sizeBytes))
                    Text(if (document.sensitive) stringResource(R.string.hidden_sensitive_encrypted_b07d) else stringResource(R.string.hidden_encrypted_bde2))
                    FilterChip(selected = !document.shared,
                        onClick = { if (document.shared) onRevoke(document.id) },
                        enabled = !state.busy && (!document.shared || state.role == Role.SURVIVOR),
                        modifier = Modifier.testTag("keepPrivate-${document.id}"),
                        label = { Text(stringResource(R.string.hidden_private_no_remote_access_dc0e)) })
                    if (!document.shared && document.id !in state.verifiedIds)
                        Text(stringResource(R.string.hidden_sharing_is_off_locally_refresh_to_confirm_fa0d))
                    Button(onClick = { onPreview(document.id) }, enabled = !state.busy) { Text(stringResource(R.string.hidden_open_document_5fc7)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.documents_share_with_selected), Modifier.weight(1f))
                        Switch(document.shared, { enabled -> if (enabled) pendingShare = document.id else onRevoke(document.id) },
                            enabled = !state.busy && state.role == Role.SURVIVOR && (document.shared || hasRecipient),
                            modifier = Modifier.testTag("shareDocument-${document.id}"))
                    }
                    Text(if (document.id !in state.verifiedIds) stringResource(R.string.hidden_remote_access_not_verified_refresh_to_check_a555)
                        else if (document.id in state.confirmedShared) stringResource(R.string.documents_shared_with_selected)
                        else stringResource(R.string.hidden_confirmed_private_no_remote_access_nothing_uploaded_a616))
                    if (onDelete != null && state.role == Role.SURVIVOR) {
                        OutlinedButton(onClick = { pendingDelete = document.id }, enabled = !state.busy,
                            modifier = Modifier.testTag("deleteDocument-${document.id}")) {
                            Text(stringResource(R.string.documents_delete), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            } }
        }
    }
    pendingShare?.takeIf { hasRecipient }?.let { id -> AlertDialog(onDismissRequest = { pendingShare = null },
        title = { Text(stringResource(R.string.hidden_share_this_document_9cb5)) },
        text = { Text(if (selectedTrusted.isEmpty()) stringResource(R.string.hidden_confirm_document_share, selectedCase!!.partnerUid)
            else stringResource(R.string.documents_confirm_trusted_share, (listOfNotNull(selectedCase?.partnerUid) + selectedTrusted.map { it.uid }).joinToString { it.takeLast(4) })) },
        confirmButton = { TextButton(onClick = { onShare(id, selectedCase, selectedTrusted); pendingShare = null }, modifier = Modifier.testTag("confirmShareDocument")) { Text(stringResource(R.string.hidden_share_encrypted_copy_21aa)) } },
        dismissButton = { TextButton(onClick = { pendingShare = null }) { Text(stringResource(R.string.hidden_cancel_77df)) } })
    }
    pendingDelete?.takeIf { onDelete != null }?.let { id -> AlertDialog(onDismissRequest = { pendingDelete = null },
        title = { Text(stringResource(R.string.documents_delete_title)) },
        text = { Text(stringResource(R.string.documents_delete_body)) },
        confirmButton = { TextButton(onClick = { onDelete?.invoke(id); pendingDelete = null }, modifier = Modifier.testTag("confirmDeleteDocument")) {
            Text(stringResource(R.string.documents_delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { pendingDelete = null }, modifier = Modifier.testTag("cancelDeleteDocument")) { Text(stringResource(R.string.hidden_cancel_77df)) } })
    }
}

@Composable
private fun SharedWithMe(state: DocumentsUiState, onPreviewShared: (SharedDocument) -> Unit) {
    Text(stringResource(R.string.hidden_documents_explicitly_shared_with_you_e953), style = MaterialTheme.typography.titleMedium)
    if (state.shared.isEmpty()) Text(stringResource(R.string.hidden_no_authorized_shared_documents_3a2b))
    state.shared.forEach { document -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
        Text(document.fileName); Text(stringResource(R.string.hidden_document_description, stringResource(document.category.categoryLabelRes()), document.mimeType))
        Button(onClick = { onPreviewShared(document) }, enabled = !state.busy) { Text(stringResource(R.string.hidden_open_encrypted_shared_document_9181)) }
    } } }
}

private fun DocCategory.labelRes(): Int = when (this) {
    DocCategory.ID -> R.string.hidden_document_category_id
    DocCategory.PASSPORT -> R.string.hidden_document_category_passport
    DocCategory.MEDICAL -> R.string.hidden_document_category_medical
    DocCategory.LEGAL -> R.string.hidden_document_category_legal
    DocCategory.PHOTO -> R.string.hidden_document_category_photo
    DocCategory.OTHER -> R.string.hidden_document_category_other
}

private fun String.categoryLabelRes(): Int = runCatching { DocCategory.valueOf(this).labelRes() }
    .getOrDefault(R.string.hidden_document_category_other)
