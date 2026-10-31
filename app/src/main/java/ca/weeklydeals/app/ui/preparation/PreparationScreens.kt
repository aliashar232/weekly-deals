package ca.weeklydeals.app.ui.preparation

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
fun PreparationRoute(repository: PreparationRepository?, medical: Boolean, modifier: Modifier = Modifier) {
    if (repository == null) { Text("Unlock your private store to continue.", modifier); return }
    val owner = remember(repository) {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }
    val model = viewModel<PreparationViewModel>(viewModelStoreOwner = owner) { PreparationViewModel(repository) }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    val state by model.state.collectAsStateWithLifecycle()
    PreparationScreen(state, medical, model::saveMedical, model::savePlan, modifier)
}

// Adapted from PHAC's safety-planning guidance and Alberta's family-violence supports.
val safetyChecklist = linkedMapOf(
    "identification" to "Identification and health cards",
    "health" to "Health information and prescriptions",
    "medication" to "Essential medication",
    "keys" to "Spare keys",
    "money" to "Cash or payment cards",
    "phone" to "Phone and charger",
    "clothes" to "Clothing and toiletries",
    "children" to "Children's and pets' essentials",
    "documents" to "Copies of important documents",
    "contacts" to "Important phone numbers",
)

@Composable
fun PreparationScreen(
    state: PreparationState,
    medical: Boolean,
    onSaveMedical: (ca.weeklydeals.app.data.local.entity.MedicalInfoEntity) -> Unit,
    onSavePlan: (ca.weeklydeals.app.data.local.entity.SafetyPlanEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.loading) { CircularProgressIndicator(modifier.testTag("preparationLoading")); return }
    if (state.loadFailed) { Text(state.error ?: "Could not load private information.", modifier); return }
    var medicalDraft by remember { mutableStateOf(state.medical) }
    var planDraft by remember { mutableStateOf(state.plan) }
    var edited by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (medical) "Medical Info" else "Safety Plan", style = MaterialTheme.typography.headlineSmall)
        Text("Saved only in your encrypted private store on this device.")
        if (medical) {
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
        } else {
            Text("Choose steps that fit your situation and are safe to take. A trusted person or local support service can help you plan.")
            Text("Identify a safe destination and a way to reach it. Agree on a way to ask someone you trust for help. Plan for children or pets. Keep essentials accessible only if safe. Use a safer device if someone may monitor yours.")
            PreparationField("Safe destination / meeting place", planDraft.safePlace, "planSafePlace", !state.busy) { planDraft = planDraft.copy(safePlace = it); edited = true }
            PreparationField("People and services I can contact", planDraft.supportPeople, "planSupportPeople", !state.busy) { planDraft = planDraft.copy(supportPeople = it); edited = true }
            PreparationField("Transport / exit options", planDraft.transport, "planTransport", !state.busy) { planDraft = planDraft.copy(transport = it); edited = true }
            PreparationField("Children, dependents, and pets", planDraft.dependents, "planDependents", !state.busy) { planDraft = planDraft.copy(dependents = it); edited = true }
            PreparationField("My notes / next steps", planDraft.notes, "planNotes", !state.busy) { planDraft = planDraft.copy(notes = it); edited = true }
            Text("Go-bag checklist — gather only what is safe and practical", style = MaterialTheme.typography.titleMedium)
            safetyChecklist.forEach { (id, label) ->
                Row {
                    Checkbox(checked = id in planDraft.checkedItems, enabled = !state.busy,
                        onCheckedChange = { checked -> planDraft = planDraft.copy(checkedItems = if (checked) planDraft.checkedItems + id else planDraft.checkedItems - id); edited = true },
                        modifier = Modifier.testTag("planCheck-$id"))
                    Text(label, Modifier.padding(top = 12.dp))
                }
            }
            Button(onClick = { onSavePlan(planDraft); edited = false }, enabled = !state.busy,
                modifier = Modifier.testTag("saveSafetyPlan")) { Text(if (state.busy) "Saving..." else "Save plan and checklist") }
            Text("Sources (opening a browser leaves the private app):")
            listOf("Public Health Agency of Canada" to "https://www.canada.ca/en/public-health/services/health-promotion/stop-family-violence/plan-your-safety.html",
                "Alberta family-violence supports" to "https://www.alberta.ca/family-violence-find-supports").forEach { (label, url) ->
                TextButton(onClick = { try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: android.content.ActivityNotFoundException) { } }) { Text(label) }
            }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (edited) Text("Unsaved changes")
        else if (state.saved > 0 && !state.busy && state.error == null) Text("Saved on this device", modifier = Modifier.testTag("preparationSaved"))
    }
}

@Composable
private fun PreparationField(label: String, value: String, tag: String, enabled: Boolean, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(value, onValueChange = onChange, label = { Text(label) }, enabled = enabled,
            readOnly = isDictating(tag), trailingIcon = dictationIcon(tag, value, onChange, enabled),
            isError = value.length > 1000, supportingText = { Text("${value.length}/1000") },
            modifier = Modifier.fillMaxWidth().testTag(tag), minLines = 2)
        DictationStatus(tag)
    }
}
