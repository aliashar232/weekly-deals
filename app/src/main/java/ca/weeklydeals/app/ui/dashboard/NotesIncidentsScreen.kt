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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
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
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val isSaving: Boolean = false,
    val actionError: String? = null,
    val savedRevision: Int = 0,
    val photoPreview: JournalPhotoPreview? = null,
)

data class JournalEntryDraft(
    val type: NoteType,
    val title: String,
    val body: String,
    val selectedPhotos: List<JournalPhotoSelection> = emptyList(),
)

private enum class EntryFilter(val label: String) {
    Notes("Notes"), Incidents("Security Events"),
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
) {
    var filter by remember { mutableStateOf(EntryFilter.Notes) }
    var showNewForm by remember { mutableStateOf(false) }
    var editEntry by remember { mutableStateOf<JournalEntryUiModel?>(null) }
    var pendingDelete by remember { mutableStateOf<JournalEntryUiModel?>(null) }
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
            "Keep a private journal or record an incident while it is fresh.",
            color = DealsMuted,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(14.dp))
        PrivateNotesNotice()
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { showNewForm = true; filter = EntryFilter.Notes },
                enabled = !state.isLoading && state.errorMessage == null && !state.isSaving,
                modifier = Modifier.weight(1f).testTag("newJournalNote"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            ) { Text("Write note") }
            Button(
                onClick = { showNewForm = true; filter = EntryFilter.Incidents },
                enabled = !state.isLoading && state.errorMessage == null && !state.isSaving,
                modifier = Modifier.weight(1f).testTag("newIncidentReport"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF765A28)),
            ) { Text("Add Incident") }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EntryFilter.entries.forEach { item ->
                FilterChip(
                    selected = filter == item,
                    onClick = { filter = item },
                    label = { Text(item.label) },
                    modifier = Modifier.testTag("journalFilter${item.name}"),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (state.actionError != null && !showNewForm && editEntry == null) {
            Text(state.actionError, color = Color(0xFFB3261E))
        }

        when {
            state.isLoading -> NotesLoading()
            state.errorMessage != null -> NotesError(state.errorMessage, onRetry)
            visibleEntries.isEmpty() -> NotesEmpty(filter = filter, onAdd = {
                showNewForm = true
            })
            else -> {
                Text(
                    if (visibleEntries.size == 1) "1 entry · Newest first" else "${visibleEntries.size} entries · Newest first",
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
                    )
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
            title = { Text(if (entry.type == NoteType.SECURITY_EVENT) "Delete incident record?" else "Delete note?") },
            text = { Text("This permanently removes this entry from your private journal.") },
            confirmButton = {
                TextButton(
                    onClick = { onDeleteEntry(entry.id); pendingDelete = null },
                    modifier = Modifier.testTag("confirmDeleteJournalEntry"),
                ) { Text("Delete", color = Color(0xFFB3261E)) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }

    state.photoPreview?.let { preview ->
        val bitmap = remember(preview.id) {
            BitmapFactory.decodeByteArray(preview.bytes, 0, preview.bytes.size)?.asImageBitmap()
        }
        AlertDialog(
            onDismissRequest = onDismissPhotoPreview,
            title = { Text("Attached photo") },
            text = {
                if (bitmap == null) {
                    Text("This photo could not be opened.")
                } else {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "Attached photo preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    )
                }
            },
            confirmButton = { TextButton(onClick = onDismissPhotoPreview) { Text("Close") } },
        )
    }
}

@Composable
private fun PrivateNotesNotice() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFFFF7E6),
        border = BorderStroke(1.dp, Color(0xFFEAD9AE)),
    ) {
        Text(
            "Notes and attached photos stay on this device in your encrypted private store. They are not synced or shared.",
            modifier = Modifier.padding(12.dp),
            color = Color(0xFF755B1B),
            fontSize = 12.sp,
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
        Text("Loading your entries...", color = DealsMuted)
    }
}

@Composable
private fun NotesError(message: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 210.dp).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Couldn't load your entries", color = DealsText, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(message, color = DealsMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onRetry, modifier = Modifier.testTag("notesRetry")) { Text("Try again") }
    }
}

@Composable
private fun NotesEmpty(filter: EntryFilter, onAdd: () -> Unit) {
    val title = when (filter) {
        EntryFilter.Notes -> "No notes yet"
        EntryFilter.Incidents -> "No incidents recorded"
    }
    val supporting = when (filter) {
        EntryFilter.Notes -> "Add a note for something you want to remember."
        EntryFilter.Incidents -> "Record an incident with the details you want to keep."
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("notesEmpty"),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFFF7F9F6),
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
                Text(if (filter == EntryFilter.Incidents) "Add Incident" else "Write a note")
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
) {
    val incident = entry.type == NoteType.SECURITY_EVENT
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("journalEntry_${entry.id}"),
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = if (incident) Color(0xFFFFF0DE) else DealsSoftGreen,
                ) {
                    Text(
                        if (incident) "INCIDENT" else "NOTE",
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        color = if (incident) Color(0xFF765A28) else DealsGreen,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.weight(1f))
                Surface(shape = CircleShape, color = Color(0xFFF1F2F0)) {
                    Text(
                        if (entry.shared) "Shared" else "Private",
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        color = DealsMuted,
                        fontSize = 10.sp,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                entry.title.ifBlank { if (incident) "Incident report" else "Untitled note" },
                color = DealsText,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Created ${formatEntryTime(entry.createdAt)}" +
                    if (entry.updatedAt > entry.createdAt) " · Edited ${formatEntryTime(entry.updatedAt)}" else "",
                color = DealsMuted,
                fontSize = 11.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(entry.body, color = DealsText, fontSize = 14.sp, maxLines = 5)
            if (entry.photos.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    if (entry.photos.size == 1) "1 photo attached" else "${entry.photos.size} photos attached",
                    color = DealsMuted,
                    fontSize = 12.sp,
                )
                entry.photos.forEachIndexed { index, photo ->
                    TextButton(
                        onClick = { onViewPhoto(photo.id) },
                        modifier = Modifier.testTag("viewJournalPhoto_${photo.id}"),
                    ) { Text("View photo ${index + 1}", color = DealsGreen) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) { Text("Edit") }
                TextButton(onClick = onDelete, modifier = Modifier.testTag("deleteJournalEntry_${entry.id}")) {
                    Text("Delete", color = Color(0xFFB3261E))
                }
            }
        }
    }
}

@Composable
private fun JournalEntryFormDialog(
    editing: JournalEntryUiModel?,
    busy: Boolean,
    errorMessage: String?,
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
        title = { Text(if (editing == null) if (isIncident) "Add Incident" else "Write a note" else "Edit entry") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (editing == null) {
                    Text("Entry type", color = DealsMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = type == NoteType.NOTE,
                            enabled = !busy,
                            onClick = { type = NoteType.NOTE },
                            label = { Text("Note") },
                        )
                        FilterChip(
                            selected = type == NoteType.SECURITY_EVENT,
                            enabled = !busy,
                            onClick = { type = NoteType.SECURITY_EVENT; selectedPhotos = emptyList() },
                            label = { Text("Security Event") },
                        )
                    }
                } else {
                    Text(if (isIncident) "Incident record" else "Private note", color = DealsMuted, fontSize = 12.sp)
                }
                OutlinedTextField(
                    value = title,
                    enabled = !busy,
                    onValueChange = { title = it },
                    label = { Text("Title (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("journalTitle"),
                )
                OutlinedTextField(
                    value = body,
                    enabled = !busy,
                    onValueChange = { body = it },
                    label = { Text(if (isIncident) "Incident details" else "Note") },
                    supportingText = { if (isIncident) Text("Describe what happened, when, where, and who was involved.") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("journalBody"),
                )
                if (type == NoteType.NOTE) {
                    val existingCount = editing?.photos?.size ?: 0
                    if (existingCount > 0) {
                        Text(
                            if (existingCount == 1) "1 photo is already attached." else "$existingCount photos are already attached.",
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
                    ) { Text("Attach photos") }
                    if (selectedPhotos.isNotEmpty()) {
                        Text(
                            if (selectedPhotos.size == 1) "1 new photo selected" else "${selectedPhotos.size} new photos selected",
                            color = DealsMuted,
                            fontSize = 12.sp,
                        )
                        selectedPhotos.forEachIndexed { index, photo ->
                            TextButton(
                                enabled = !busy,
                                onClick = { selectedPhotos = selectedPhotos.filterNot { it.id == photo.id } },
                                modifier = Modifier.testTag("removeSelectedPhoto_${photo.id}"),
                            ) { Text("Remove selected photo ${index + 1}", color = DealsGreen) }
                        }
                    }
                    Text("Photos are compressed and encrypted on this device.", color = DealsMuted, fontSize = 11.sp)
                }
                if (showError && body.isBlank()) {
                    Text("Add some details before saving.", color = Color(0xFFB3261E), fontSize = 12.sp)
                }
                if (errorMessage != null) Text(errorMessage, color = Color(0xFFB3261E))
                Text(
                    "The original created date is kept when you edit this entry.",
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
            ) { Text(if (busy) "Saving..." else "Save entry") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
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
                        title = "Incident report",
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
            state = NotesIncidentsUiState(errorMessage = "Please try again."),
            onRetry = {},
            onSaveEntry = { _, _ -> },
            onDeleteEntry = {},
        )
    }
}
