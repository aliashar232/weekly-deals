package ca.weeklydeals.app.ui.dashboard

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.data.local.ChainVerification
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsChip
import ca.weeklydeals.app.ui.theme.DealsDanger
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsIncident
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsOnWarning
import ca.weeklydeals.app.ui.theme.DealsPanel
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.DealsWarning
import ca.weeklydeals.app.ui.theme.DealsWarningBorder
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.text.DateFormat
import java.util.Date
import java.util.UUID

/** Display model for private journal entries. Keep title/body in the local encrypted store. */
data class JournalEntryUiModel(
    val id: String,
    val type: NoteType,
    val title: String,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
    val shared: Boolean = false,
    val photos: List<JournalPhotoUiModel> = emptyList(),
)

data class JournalPhotoUiModel(val id: String, val mimeType: String, val createdAt: Long)

data class JournalPhotoPreview(val id: String, val bytes: ByteArray)

data class JournalPhotoSelection(val id: String, val uri: Uri)

data class NotesIncidentsUiState(
    val entries: List<JournalEntryUiModel> = emptyList(),
    val chainStatus: ChainVerification? = null,
    val isLoading: Boolean = false,
    val errorMessage: UiText? = null,
    val isSaving: Boolean = false,
    val actionError: UiText? = null,
    val savedRevision: Int = 0,
    val photoPreview: JournalPhotoPreview? = null,
    val failedDeletionId: String? = null,
)

data class JournalEntryDraft(
    val type: NoteType,
    val title: String,
    val body: String,
    val selectedPhotos: List<JournalPhotoSelection> = emptyList(),
)

private enum class EntryFilter(val labelRes: Int) {
    Notes(R.string.hjc_notes), Incidents(R.string.hjc_security_events),
}

@Composable
fun NotesIncidentsScreen(
    state: NotesIncidentsUiState,
    onRetry: () -> Unit,
    /** Null id creates a new record; edits retain their original type and creation timestamp. */
    onSaveEntry: (id: String?, draft: JournalEntryDraft) -> Unit,
    onDeleteEntry: (id: String) -> Unit,
    onViewPhoto: (String) -> Unit = {},
    onDismissPhotoPreview: () -> Unit = {},
    modifier: Modifier = Modifier,
    onQuickExit: () -> Unit = {},
) {
    var filter by remember { mutableStateOf(EntryFilter.Notes) }
    var showNewForm by remember { mutableStateOf(false) }
    var editEntry by remember { mutableStateOf<JournalEntryUiModel?>(null) }
    var pendingDelete by remember { mutableStateOf<JournalEntryUiModel?>(null) }
    val sharedEntries = ca.weeklydeals.app.ui.entries.LocalSharedEntries.current
    var sharing by remember { mutableStateOf<JournalEntryUiModel?>(null) }
    sharing?.let { entry ->
        if (sharedEntries != null) ca.weeklydeals.app.ui.entries.ShareEntryDialog(
            sharedEntries,
            ca.weeklydeals.app.data.remote.SharedEntry(entry.id, entry.type, entry.title, entry.body),
            onDismiss = { sharing = null }, onQuickExit = onQuickExit,
        )
    }
    val visibleEntries = remember(state.entries, filter) {
        state.entries
            .filter { entry ->
                when (filter) {
                    EntryFilter.Notes -> entry.type == NoteType.NOTE
                    EntryFilter.Incidents -> entry.type == NoteType.SECURITY_EVENT
                }
            }
            .sortedByDescending(JournalEntryUiModel::createdAt)
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(
            stringResource(R.string.hjc_journal_intro),
            color = DealsMuted,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(14.dp))
        PrivateNotesNotice()
        if (!state.isLoading && state.errorMessage == null && state.entries.isNotEmpty()) {
            state.chainStatus?.let { status ->
                Spacer(Modifier.height(10.dp))
                RecordIntegrityBadge(status)
            }
        }
        if (!state.isLoading && state.errorMessage == null) JournalTimeline(state.entries, onQuickExit)
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { showNewForm = true; filter = EntryFilter.Notes },
                enabled = !state.isLoading && state.errorMessage == null && !state.isSaving,
                modifier = Modifier.weight(1f).testTag("newJournalNote"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            ) { Text(stringResource(R.string.hjc_write_note)) }
            Button(
                onClick = { showNewForm = true; filter = EntryFilter.Incidents },
                enabled = !state.isLoading && state.errorMessage == null && !state.isSaving,
                modifier = Modifier.weight(1f).testTag("newIncidentReport"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DealsIncident),
            ) { Text(stringResource(R.string.hjc_add_incident)) }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EntryFilter.entries.forEach { item ->
                FilterChip(
                    selected = filter == item,
                    onClick = { filter = item },
                    label = { Text(stringResource(item.labelRes)) },
                    modifier = Modifier.testTag("journalFilter${item.name}"),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (state.actionError != null && state.failedDeletionId == null && !showNewForm && editEntry == null) {
            Text(state.actionError.asString(), color = DealsDanger)
        }

        when {
            state.isLoading -> NotesLoading()
            state.errorMessage != null -> NotesError(state.errorMessage, onRetry)
            visibleEntries.isEmpty() -> NotesEmpty(filter = filter, onAdd = {
                showNewForm = true
            })
            else -> {
                Text(
                    pluralStringResource(R.plurals.hjc_entry_count, visibleEntries.size, visibleEntries.size),
                    color = DealsMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                visibleEntries.forEach { entry ->
                    JournalEntryCard(
                        entry = entry,
                        onEdit = { editEntry = entry },
                        onDelete = { pendingDelete = entry },
                        onViewPhoto = onViewPhoto,
                        onShare = if (sharedEntries != null) ({ sharing = entry }) else null,
                    )
                    if (state.failedDeletionId == entry.id) {
                        state.actionError?.let {
                            Text(it.asString(), color = DealsDanger, modifier = Modifier.testTag("journalDeletionFailed"))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    LaunchedEffect(state.savedRevision) {
        if (state.savedRevision > 0) {
            showNewForm = false
            editEntry = null
        }
    }
    val currentEdit = editEntry
    if (showNewForm || currentEdit != null) {
        JournalEntryFormDialog(
            editing = currentEdit,
            busy = state.isSaving,
            errorMessage = state.actionError,
            initialType = if (filter == EntryFilter.Incidents) NoteType.SECURITY_EVENT else NoteType.NOTE,
            onDismiss = { if (!state.isSaving) { showNewForm = false; editEntry = null } },
            onSave = { draft ->
                onSaveEntry(currentEdit?.id, draft)
            },
        )
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(if (entry.type == NoteType.SECURITY_EVENT) stringResource(R.string.hjc_delete_incident) else stringResource(R.string.hjc_delete_note)) },
            text = {
                Column {
                    Text(stringResource(R.string.hjc_delete_description))
                    if (sharedEntries != null) Text(stringResource(R.string.entry_delete_sharing_notice))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { onDeleteEntry(entry.id); pendingDelete = null },
                    modifier = Modifier.testTag("confirmDeleteJournalEntry"),
                ) { Text(stringResource(R.string.hjc_delete), color = DealsDanger) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.hjc_cancel)) } },
        )
    }

    state.photoPreview?.let { preview ->
        val bitmap = remember(preview.id) {
            BitmapFactory.decodeByteArray(preview.bytes, 0, preview.bytes.size)?.asImageBitmap()
        }
        AlertDialog(
            onDismissRequest = onDismissPhotoPreview,
            title = { Text(stringResource(R.string.hjc_attached_photo)) },
            text = {
                if (bitmap == null) {
                    Text(stringResource(R.string.hjc_photo_open_error))
                } else {
                    Image(
                        bitmap = bitmap,
                        contentDescription = stringResource(R.string.hjc_photo_preview_description),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    )
                }
            },
            confirmButton = { TextButton(onClick = onDismissPhotoPreview) { Text(stringResource(R.string.hjc_close)) } },
        )
    }
}

@Composable
private fun PrivateNotesNotice() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = DealsWarning,
        border = BorderStroke(1.dp, DealsWarningBorder),
    ) {
        Text(
            stringResource(R.string.hjc_notes_privacy),
            modifier = Modifier.padding(12.dp),
            color = DealsOnWarning,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun RecordIntegrityBadge(status: ChainVerification) {
    val intact = status is ChainVerification.Intact
    val label = when (status) {
        is ChainVerification.Intact -> pluralStringResource(
            R.plurals.evidence_record_intact,
            status.verifiedCount,
            status.verifiedCount,
        )
        is ChainVerification.Broken -> stringResource(
            R.string.evidence_record_changed,
            status.firstBrokenIndex,
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("recordIntegrityBadge"),
        shape = RoundedCornerShape(12.dp),
        color = if (intact) DealsSoftGreen else DealsWarning,
        border = BorderStroke(1.dp, if (intact) DealsGreen.copy(alpha = 0.25f) else DealsWarningBorder),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            color = if (intact) DealsGreen else DealsOnWarning,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun NotesLoading() {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 210.dp).testTag("notesLoading"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        androidx.compose.material3.CircularProgressIndicator(color = DealsGreen, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.hjc_notes_loading), color = DealsMuted)
    }
}

@Composable
private fun NotesError(message: UiText, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 210.dp).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.hjc_notes_load_title), color = DealsText, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(message.asString(), color = DealsMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onRetry, modifier = Modifier.testTag("notesRetry")) { Text(stringResource(R.string.hjc_retry)) }
    }
}

@Composable
private fun NotesEmpty(filter: EntryFilter, onAdd: () -> Unit) {
    val title = when (filter) {
        EntryFilter.Notes -> stringResource(R.string.hjc_notes_empty)
        EntryFilter.Incidents -> stringResource(R.string.hjc_incidents_empty)
    }
    val supporting = when (filter) {
        EntryFilter.Notes -> stringResource(R.string.hjc_note_empty_description)
        EntryFilter.Incidents -> stringResource(R.string.hjc_incidents_empty_description)
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("notesEmpty"),
        shape = RoundedCornerShape(16.dp),
        color = DealsPanel,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, color = DealsText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(supporting, color = DealsMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onAdd) {
                Text(if (filter == EntryFilter.Incidents) stringResource(R.string.hjc_add_incident) else stringResource(R.string.hjc_write_a_note))
            }
        }
    }
}

@Composable
private fun JournalEntryCard(
    entry: JournalEntryUiModel,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onViewPhoto: (String) -> Unit,
    onShare: (() -> Unit)?,
) {
    val incident = entry.type == NoteType.SECURITY_EVENT
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("journalEntry_${entry.id}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = if (incident) DealsWarning else DealsSoftGreen,
                ) {
                    Text(
                        if (incident) stringResource(R.string.hjc_incident_badge) else stringResource(R.string.hjc_note_badge),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        color = if (incident) DealsIncident else DealsGreen,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.weight(1f))
                Surface(shape = CircleShape, color = DealsChip) {
                    Text(
                        if (entry.shared) stringResource(R.string.hjc_shared) else stringResource(R.string.hjc_private),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        color = DealsMuted,
                        fontSize = 10.sp,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                entry.title.ifBlank { if (incident) stringResource(R.string.hjc_incident_report) else stringResource(R.string.hjc_untitled_note) },
                color = DealsText,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (entry.updatedAt > entry.createdAt) stringResource(R.string.hjc_created_edited, formatEntryTime(entry.createdAt), formatEntryTime(entry.updatedAt))
                else stringResource(R.string.hjc_created, formatEntryTime(entry.createdAt)),
                color = DealsMuted,
                fontSize = 11.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(entry.body, color = DealsText, fontSize = 14.sp, maxLines = 5)
            if (entry.photos.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    pluralStringResource(R.plurals.hjc_photos_attached, entry.photos.size, entry.photos.size),
                    color = DealsMuted,
                    fontSize = 12.sp,
                )
                entry.photos.forEachIndexed { index, photo ->
                    TextButton(
                        onClick = { onViewPhoto(photo.id) },
                        modifier = Modifier.testTag("viewJournalPhoto_${photo.id}"),
                    ) { Text(stringResource(R.string.hjc_view_photo, index + 1), color = DealsGreen) }
                }
            }
            Spacer(Modifier.height(8.dp))
            onShare?.let {
                TextButton(onClick = it, modifier = Modifier.testTag("shareJournalEntry_${entry.id}")) {
                    Text(stringResource(R.string.manage_entry_sharing))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.hjc_edit)) }
                TextButton(onClick = onDelete, modifier = Modifier.testTag("deleteJournalEntry_${entry.id}")) {
                    Text(stringResource(R.string.hjc_delete), color = DealsDanger)
                }
            }
        }
    }
}

@Composable
private fun JournalEntryFormDialog(
    editing: JournalEntryUiModel?,
    busy: Boolean,
    errorMessage: UiText?,
    initialType: NoteType,
    onDismiss: () -> Unit,
    onSave: (JournalEntryDraft) -> Unit,
) {
    var type by remember(editing?.id) { mutableStateOf(editing?.type ?: initialType) }
    var title by remember(editing?.id) { mutableStateOf(editing?.title.orEmpty()) }
    var body by remember(editing?.id) { mutableStateOf(editing?.body.orEmpty()) }
    var selectedPhotos by remember(editing?.id) { mutableStateOf(emptyList<JournalPhotoSelection>()) }
    var showError by remember { mutableStateOf(false) }
    val isIncident = type == NoteType.SECURITY_EVENT
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4),
    ) { uris ->
        val existingCount = editing?.photos?.size ?: 0
        val remaining = (4 - existingCount - selectedPhotos.size).coerceAtLeast(0)
        val additions = uris
            .filterNot { uri -> selectedPhotos.any { it.uri == uri } }
            .take(remaining)
            .map { uri -> JournalPhotoSelection(UUID.randomUUID().toString(), uri) }
        selectedPhotos = selectedPhotos + additions
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) if (isIncident) stringResource(R.string.hjc_add_incident) else stringResource(R.string.hjc_write_a_note) else stringResource(R.string.hjc_edit_entry)) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (editing == null) {
                    Text(stringResource(R.string.hjc_entry_type), color = DealsMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = type == NoteType.NOTE,
                            enabled = !busy,
                            onClick = { type = NoteType.NOTE },
                            label = { Text(stringResource(R.string.hjc_note)) },
                        )
                        FilterChip(
                            selected = type == NoteType.SECURITY_EVENT,
                            enabled = !busy,
                            onClick = { type = NoteType.SECURITY_EVENT },
                            label = { Text(stringResource(R.string.hjc_security_event)) },
                        )
                    }
                } else {
                    Text(if (isIncident) stringResource(R.string.hjc_incident_record) else stringResource(R.string.hjc_private_note), color = DealsMuted, fontSize = 12.sp)
                }
                OutlinedTextField(
                    value = title,
                    enabled = !busy,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.hjc_title_optional)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("journalTitle"),
                )
                OutlinedTextField(
                    value = body,
                    enabled = !busy,
                    onValueChange = { body = it },
                    label = { Text(if (isIncident) stringResource(R.string.hjc_incident_details) else stringResource(R.string.hjc_note)) },
                    supportingText = { if (isIncident) Text(stringResource(R.string.hjc_incident_hint)) },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("journalBody"),
                )
                // Photos can back up notes and Security Events alike (#125).
                run {
                    val existingCount = editing?.photos?.size ?: 0
                    if (existingCount > 0) {
                        Text(
                            pluralStringResource(R.plurals.hjc_photos_already_attached, existingCount, existingCount),
                            color = DealsMuted,
                            fontSize = 12.sp,
                        )
                    }
                    OutlinedButton(
                        enabled = !busy && existingCount + selectedPhotos.size < 4,
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("attachNotePhoto"),
                    ) { Text(stringResource(R.string.hjc_attach_photos)) }
                    if (selectedPhotos.isNotEmpty()) {
                        Text(
                            pluralStringResource(R.plurals.hjc_photos_selected, selectedPhotos.size, selectedPhotos.size),
                            color = DealsMuted,
                            fontSize = 12.sp,
                        )
                        selectedPhotos.forEachIndexed { index, photo ->
                            TextButton(
                                enabled = !busy,
                                onClick = { selectedPhotos = selectedPhotos.filterNot { it.id == photo.id } },
                                modifier = Modifier.testTag("removeSelectedPhoto_${photo.id}"),
                            ) { Text(stringResource(R.string.hjc_remove_selected_photo, index + 1), color = DealsGreen) }
                        }
                    }
                    Text(stringResource(R.string.hjc_photos_privacy), color = DealsMuted, fontSize = 11.sp)
                }
                if (showError && body.isBlank()) {
                    Text(stringResource(R.string.hjc_add_details), color = DealsDanger, fontSize = 12.sp)
                }
                if (errorMessage != null) Text(errorMessage.asString(), color = DealsDanger)
                Text(
                    stringResource(R.string.hjc_original_date),
                    color = DealsMuted,
                    fontSize = 11.sp,
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    showError = true
                    if (body.isNotBlank()) {
                        onSave(
                            JournalEntryDraft(
                                type = type,
                                title = title.trim(),
                                body = body.trim(),
                                selectedPhotos = selectedPhotos,
                            ),
                        )
                    }
                },
                modifier = Modifier.testTag("saveJournalEntry"),
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            ) { Text(if (busy) stringResource(R.string.hjc_saving) else stringResource(R.string.hjc_save_entry)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.hjc_cancel)) } },
    )
}

private fun formatEntryTime(time: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))

@Preview(name = "Notes and incidents - empty", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun NotesEmptyPreview() {
    WeeklyDealsTheme {
        NotesIncidentsScreen(
            state = NotesIncidentsUiState(),
            onRetry = {},
            onSaveEntry = { _, _ -> },
            onDeleteEntry = {},
        )
    }
}

@Preview(name = "Notes and incidents - entries", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun NotesEntriesPreview() {
    WeeklyDealsTheme {
        NotesIncidentsScreen(
            state = NotesIncidentsUiState(
                entries = listOf(
                    JournalEntryUiModel(
                        id = "note-preview",
                        type = NoteType.NOTE,
                        title = "Things to remember",
                        body = "Keep these details in my private journal for later.",
                        createdAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                    ),
                    JournalEntryUiModel(
                        id = "incident-preview",
                        type = NoteType.SECURITY_EVENT,
                        title = stringResource(R.string.hjc_incident_report),
                        body = "A sample incident entry for layout review. Use fictional information in previews.",
                        createdAt = System.currentTimeMillis() - 86_400_000,
                        updatedAt = System.currentTimeMillis() - 86_400_000,
                    ),
                ),
            ),
            onRetry = {},
            onSaveEntry = { _, _ -> },
            onDeleteEntry = {},
        )
    }
}

@Preview(name = "Notes and incidents - loading", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun NotesLoadingPreview() {
    WeeklyDealsTheme {
        NotesIncidentsScreen(
            state = NotesIncidentsUiState(isLoading = true),
            onRetry = {},
            onSaveEntry = { _, _ -> },
            onDeleteEntry = {},
        )
    }
}

@Preview(name = "Notes and incidents - error", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun NotesErrorPreview() {
    WeeklyDealsTheme {
        NotesIncidentsScreen(
            state = NotesIncidentsUiState(errorMessage = UiText.Resource(R.string.hjc_retry)),
            onRetry = {},
            onSaveEntry = { _, _ -> },
            onDeleteEntry = {},
        )
    }
}
