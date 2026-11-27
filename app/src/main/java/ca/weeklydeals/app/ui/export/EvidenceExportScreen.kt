package ca.weeklydeals.app.ui.export

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.export.EvidenceExporter
import ca.weeklydeals.app.data.export.EvidenceExports
import ca.weeklydeals.app.data.export.EvidenceSelection
import ca.weeklydeals.app.data.export.SharedEvidencePdf
import ca.weeklydeals.app.data.export.evidenceShareIntent
import ca.weeklydeals.app.data.export.evidencePreviewIntent
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@Composable
fun EvidenceExportRoute(
    repository: NoteRepository,
    verifyPin: suspend (String) -> Boolean,
    modifier: Modifier = Modifier,
    onShare: ((SharedEvidencePdf) -> Unit)? = null,
    onPreview: ((SharedEvidencePdf) -> Unit)? = null,
) {
    val context = LocalContext.current
    val exporter = remember(repository, context) { EvidenceExporter(context, repository) }
    // Owned by this page, not the Activity: leaving it cancels work and drops pending results.
    val vm = remember(exporter, verifyPin) {
        EvidenceExportViewModel(verifyPin, exporter::create) { EvidenceExports.discard(it.uri) }
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var previewRequested by remember { mutableStateOf(false) }
    // Read while composing, so the chooser titles follow configuration changes (Lint).
    val previewTitle = stringResource(R.string.evidence_preview)
    val shareTitle = stringResource(R.string.evidence_share_title)
    DisposableEffect(vm, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) vm.close() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); vm.close() }
    }
    LaunchedEffect(state.pdf) {
        if (state.pdf != null && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            val pdf = vm.takeForSharing() ?: return@LaunchedEffect
            try {
                if (previewRequested) {
                    if (onPreview != null) onPreview(pdf)
                    else context.startActivity(Intent.createChooser(evidencePreviewIntent(pdf.uri), previewTitle))
                } else {
                    if (onShare != null) onShare(pdf)
                    else context.startActivity(Intent.createChooser(evidenceShareIntent(pdf.uri), shareTitle))
                }
            } catch (_: Exception) { vm.shareFailed(pdf) }
        }
    }
    EvidenceExportScreen(state, { pin, selection, preview -> previewRequested = preview; vm.submit(pin, selection) }, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EvidenceExportScreen(
    state: EvidenceExportState,
    onExport: (String, EvidenceSelection, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = remember { LocalDate.now() }
    val zone = remember { ZoneId.systemDefault() }
    var first by remember { mutableStateOf(today.minusDays(6)) }
    var last by remember { mutableStateOf(today) }
    var notes by remember { mutableStateOf(true) }
    var events by remember { mutableStateOf(true) }
    var pickingStart by remember { mutableStateOf<Boolean?>(null) }
    var pending by remember { mutableStateOf<EvidenceSelection?>(null) }
    var preview by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) { pin = ""; pending = null; pickingStart = null }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val selection = EvidenceSelection.parse(first.toString(), last.toString(), notes, events, zone)
    Column(modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.evidence_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("evidenceTitle"))
        Text(stringResource(R.string.evidence_intro), color = DealsMuted)
        Text(stringResource(R.string.evidence_dates), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { first = today.minusDays(6); last = today }, enabled = !state.busy, modifier = Modifier.weight(1f).testTag("evidenceWeek")) { Text(stringResource(R.string.evidence_week)) }
            OutlinedButton(onClick = { first = today.minusDays(29); last = today }, enabled = !state.busy, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.evidence_month)) }
        }
        OutlinedButton(onClick = { pickingStart = true }, enabled = !state.busy, modifier = Modifier.fillMaxWidth().testTag("evidenceStart")) {
            Text(stringResource(R.string.evidence_from, first.toString()))
        }
        OutlinedButton(onClick = { pickingStart = false }, enabled = !state.busy, modifier = Modifier.fillMaxWidth().testTag("evidenceEnd")) {
            Text(stringResource(R.string.evidence_through, last.toString()))
        }
        Text(stringResource(R.string.evidence_date_detail, zone.id), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        if (last.isBefore(first)) Text(stringResource(R.string.evidence_dates_invalid), color = MaterialTheme.colorScheme.error)
        Text(stringResource(R.string.evidence_types), style = MaterialTheme.typography.titleMedium)
        EntryTypeOption(stringResource(R.string.evidence_notes), notes, !state.busy, "evidenceNotes") { notes = it }
        EntryTypeOption(stringResource(R.string.evidence_events), events, !state.busy, "evidenceEvents") { events = it }
        if (!notes && !events) Text(stringResource(R.string.evidence_type_required), color = MaterialTheme.colorScheme.error)
        Surface(shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.evidence_included), style = MaterialTheme.typography.titleSmall, color = DealsGreen)
                Text(stringResource(R.string.evidence_included_detail), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.evidence_timeline_summary_detail), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.evidence_privacy), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
            }
        }
        state.error?.let { error ->
            Text(stringResource(when (error) {
                EvidenceExportError.PIN_FORMAT -> R.string.evidence_pin_format
                EvidenceExportError.WRONG_PIN -> R.string.evidence_pin_wrong
                EvidenceExportError.VERIFY_FAILED -> R.string.evidence_pin_failed
                EvidenceExportError.EMPTY -> R.string.evidence_empty
                EvidenceExportError.TOO_LARGE -> R.string.evidence_too_large
                EvidenceExportError.EXPORT_FAILED -> R.string.evidence_failed
                EvidenceExportError.SHARE_FAILED -> R.string.evidence_share_failed
            }), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("evidenceError"))
        }
        OutlinedButton(onClick = { preview = true; pending = selection; pin = "" }, enabled = selection != null && !state.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("evidencePreview")) {
            Text(stringResource(R.string.evidence_preview))
        }
        Button(onClick = { preview = false; pending = selection; pin = "" }, enabled = selection != null && !state.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("evidenceExport")) {
            Text(stringResource(R.string.evidence_action))
        }
        if (state.busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("evidenceBusy")) {
            CircularProgressIndicator(Modifier.size(24.dp))
            Text(stringResource(R.string.evidence_working))
        }
    }
    pickingStart?.let { start ->
        val selected = if (start) first else last
        val picker = rememberDatePickerState(initialSelectedDateMillis = selected.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { pickingStart = null }, confirmButton = {
            TextButton(onClick = {
                picker.selectedDateMillis?.let {
                    val date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    if (start) first = date else last = date
                }
                pickingStart = null
            }, enabled = picker.selectedDateMillis != null) { Text(stringResource(R.string.evidence_choose_date)) }
        }, dismissButton = { TextButton(onClick = { pickingStart = null }) { Text(stringResource(R.string.evidence_cancel)) } }) {
            DatePicker(picker)
        }
    }
    pending?.let { requested ->
        AlertDialog(onDismissRequest = { pending = null; pin = "" },
            title = { Text(stringResource(R.string.evidence_pin_title)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.evidence_pin_detail))
                OutlinedTextField(value = pin, onValueChange = { pin = it.filter { c -> c in '0'..'9' }.take(6) },
                    label = { Text(stringResource(R.string.evidence_pin)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().testTag("evidencePin"))
            } },
            confirmButton = { TextButton(onClick = {
                val entered = pin
                pin = ""; pending = null
                onExport(entered, requested, preview)
            }, enabled = pin.length == 6, modifier = Modifier.testTag("evidenceConfirm")) { Text(stringResource(R.string.evidence_continue)) } },
            dismissButton = { TextButton(onClick = { pending = null; pin = "" }, modifier = Modifier.testTag("evidenceCancel")) { Text(stringResource(R.string.evidence_cancel)) } },
        )
    }
}

@Composable
private fun EntryTypeOption(label: String, checked: Boolean, enabled: Boolean, tag: String, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = change).testTag(tag),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label, Modifier.padding(start = 8.dp))
    }
}
