package ca.weeklydeals.app.ui.preparation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.data.repository.PreparationRepository
import ca.weeklydeals.app.ui.components.DictationStatus
import ca.weeklydeals.app.ui.components.dictationIcon
import ca.weeklydeals.app.ui.components.isDictating

@Composable
fun PreparationRoute(repository: PreparationRepository?, modifier: Modifier = Modifier) {
    if (repository == null) { Text("Unlock your private store to continue.", modifier); return }
    val owner = rememberPrivateViewModelOwner(repository)
    val model = viewModel<PreparationViewModel>(viewModelStoreOwner = owner) { PreparationViewModel(repository) }
    val state by model.state.collectAsStateWithLifecycle()
    PreparationScreen(state, model::saveMedical, modifier)
}

/** Keeps a screen's ViewModel only while the screen is open, so nothing outlives the lock. */
@Composable
internal fun rememberPrivateViewModelOwner(key: Any): ViewModelStoreOwner {
    val owner = remember(key) {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    return owner
}

@Composable
fun PreparationScreen(
    state: PreparationState,
    onSaveMedical: (ca.weeklydeals.app.data.local.entity.MedicalInfoEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.loading) { CircularProgressIndicator(modifier.testTag("preparationLoading")); return }
    if (state.loadFailed) { Text(state.error ?: "Could not load private information.", modifier); return }
    var medicalDraft by remember { mutableStateOf(state.medical) }
    var edited by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Medical Info", style = MaterialTheme.typography.headlineSmall)
        Text("Saved only in your encrypted private store on this device.")
        Text("These fields are separate from your existing profile-sharing settings. Nothing is uploaded when you save.")
        PreparationField("Allergies", medicalDraft.allergies, "medicalAllergies", !state.busy) { medicalDraft = medicalDraft.copy(allergies = it); edited = true }
        PreparationField("Conditions", medicalDraft.conditions, "medicalConditions", !state.busy) { medicalDraft = medicalDraft.copy(conditions = it); edited = true }
        PreparationField("Medications", medicalDraft.medications, "medicalMedications", !state.busy) { medicalDraft = medicalDraft.copy(medications = it); edited = true }
        PreparationField("Notes", medicalDraft.notes, "medicalNotes", !state.busy) { medicalDraft = medicalDraft.copy(notes = it); edited = true }
        Row {
            Switch(checked = medicalDraft.attachToAlerts, enabled = !state.busy,
                onCheckedChange = { medicalDraft = medicalDraft.copy(attachToAlerts = it); edited = true }, modifier = Modifier.testTag("attachMedicalToAlerts"))
            Text("Attach this information to new alerts", Modifier.padding(start = 12.dp))
        }
        Text("Off by default. When enabled and saved, a copy is sent with your next alert to its accepted trusted recipients and authorized admins. Remote access ends when the alert is resolved. It is not added to old alerts.")
        Button(onClick = { onSaveMedical(medicalDraft); edited = false }, enabled = !state.busy,
            modifier = Modifier.testTag("saveMedical")) { Text(if (state.busy) "Saving..." else "Save medical info") }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (edited) Text("Unsaved changes")
        else if (state.saved > 0 && !state.busy && state.error == null) Text("Saved on this device", modifier = Modifier.testTag("preparationSaved"))
    }
}

@Composable
internal fun PreparationField(label: String, value: String, tag: String, enabled: Boolean, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(value, onValueChange = onChange, label = { Text(label) }, enabled = enabled,
            readOnly = isDictating(tag), trailingIcon = dictationIcon(tag, value, onChange, enabled),
            isError = value.length > 1000, supportingText = { Text("${value.length}/1000") },
            modifier = Modifier.fillMaxWidth().testTag(tag), minLines = 2)
        DictationStatus(tag)
    }
}
