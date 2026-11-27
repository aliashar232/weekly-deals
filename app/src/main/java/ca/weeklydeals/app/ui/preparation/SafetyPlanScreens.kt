package ca.weeklydeals.app.ui.preparation

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.PreparationRepository
import ca.weeklydeals.app.ui.resources.ResourceLinks
import kotlinx.coroutines.flow.flowOf

/**
 * What the plan needs from outside itself. The pickers live above the dashboard because using
 * them can leave the app, which locks it (design doc 3.2.11): the result then arrives while the
 * cover is showing, and is only used after the next unlock, the same way Documents works. Newer
 * Android versions show the contacts picker as a sheet over the app, which doesn't lock it.
 */
data class SafetyPlanLinks(
    val pendingContact: Uri? = null,
    val pendingExport: Uri? = null,
    val pickPhoneContact: () -> Unit = {},
    val chooseExportFile: () -> Unit = {},
    val contactHandled: () -> Unit = {},
    val exportHandled: () -> Unit = {},
    /** "See more services": the Nearby services map (#48), or Resources when it isn't available. */
    val openServices: () -> Unit = {},
)

private data class CrisisLine(val label: Int, val display: String, val phone: String)

private val crisisLines = listOf(
    CrisisLine(R.string.safety_plan_line_emergency, "911", "911"),
    CrisisLine(R.string.safety_plan_line_crisis, "9-8-8", "988"),
    CrisisLine(R.string.safety_plan_line_family, "310-1818", "310-1818"),
)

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
    "documents" to "Copies of important documents (birth certificates, passports, court orders, immigration papers)",
    "contacts" to "Important phone numbers",
)

private val planSources = listOf(
    "Public Health Agency of Canada" to "https://www.canada.ca/en/public-health/services/health-promotion/stop-family-violence/plan-your-safety.html",
    "Alberta family-violence supports" to "https://www.alberta.ca/family-violence-find-supports",
)

@Composable
fun SafetyPlanRoute(
    repository: PreparationRepository?,
    contacts: ContactRepository?,
    links: SafetyPlanLinks,
    modifier: Modifier = Modifier,
    onCall: ((String) -> Unit)? = null,
) {
    if (repository == null) { Text(stringResource(R.string.safety_plan_unlock), modifier); return }
    val owner = rememberPrivateViewModelOwner(repository)
    val model = viewModel<SafetyPlanViewModel>(viewModelStoreOwner = owner) {
        SafetyPlanViewModel(repository, contacts?.observeAll() ?: flowOf(emptyList()))
    }
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val call: (String) -> Unit = onCall ?: { phone ->
        // Opens the dialer for review and never places the call itself.
        try { ResourceLinks.dial(phone)?.let(context::startActivity) } catch (_: ActivityNotFoundException) { }
    }
    val sections = planSections(state)
    val latestSections by rememberUpdatedState(sections)
    val pdfTitle = stringResource(R.string.safety_plan_my_plan)
    val resolver = context.applicationContext.contentResolver
    LaunchedEffect(links.pendingContact, state.loading) {
        val uri = links.pendingContact
        if (uri == null || state.loading) return@LaunchedEffect
        model.startEditing(SafetyPlanStep.PEOPLE)
        val picked = readPickedContact(resolver, uri)
        if (picked != null) model.addContact(picked.name, picked.phone) else model.contactFailed()
        links.contactHandled()
    }
    LaunchedEffect(links.pendingExport, state.loading) {
        val uri = links.pendingExport
        if (uri == null || state.loading) return@LaunchedEffect
        model.exportFinished(exportPlanPdf(resolver, uri, pdfTitle, latestSections))
        links.exportHandled()
    }
    var showHandoffCard by remember { mutableStateOf(false) }
    val readText = if (state.showPlan) {
        sections.joinToString(". ") { section -> section.title + ". " + section.lines.joinToString(". ") }
    } else {
        stringResource(stepText(state.step).prompt)
    }
    Column(modifier) {
        if (!state.loading && !state.loadFailed) {
            ca.weeklydeals.app.ui.components.ReadAloudButton(readText, Modifier.padding(horizontal = 20.dp))
        }
        Box(Modifier.weight(1f)) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.testTag("planLoading"))
                state.loadFailed -> Text(stringResource(R.string.safety_plan_load_failed))
                state.showPlan -> MyPlanScreen(state, sections, model, links, call, { showHandoffCard = true }, Modifier)
                else -> SafetyPlanBuilder(state, model, links, call, { showHandoffCard = true }, Modifier)
            }
        }
    }
    if (showHandoffCard) {
        val prefill = remember(state.plan, state.contacts) {
            HandoffCardFormatter.prefillFromPlan(state.plan, state.contacts)
        }
        HandoffCardFullScreen(
            initial = prefill,
            onClose = { showHandoffCard = false },
        )
    }
}

@Composable
private fun planSections(state: SafetyPlanState): List<PlanSection> {
    val plan = state.plan
    val lines = crisisLines.map { "${stringResource(it.label)}: ${it.display}" }
    val people = state.contacts.map { "${it.name}: ${it.phone}" } + plan.supportPeople
    val checked = safetyChecklist.filterKeys { it in plan.checkedItems }.values.toList()
    return listOf(
        PlanSection(stringResource(R.string.safety_plan_warning_title), listOf(plan.warningSigns)),
        PlanSection(stringResource(R.string.safety_plan_moment_title), listOf(plan.copingSteps)),
        PlanSection(stringResource(R.string.safety_plan_places_title), listOf(plan.safePlace, plan.transport)),
        PlanSection(stringResource(R.string.safety_plan_people_title), people),
        PlanSection(stringResource(R.string.safety_plan_services_title), lines + plan.services),
        PlanSection(stringResource(R.string.safety_plan_safer_title), listOf(plan.saferSteps, plan.dependents) + checked),
        PlanSection(stringResource(R.string.safety_plan_reasons_title), listOf(plan.reasons, plan.notes)),
    ).map { it.copy(lines = it.lines.filter(String::isNotBlank)) }.filter { it.lines.isNotEmpty() }
}

@Composable
private fun SafetyPlanBuilder(
    state: SafetyPlanState,
    model: SafetyPlanViewModel,
    links: SafetyPlanLinks,
    onCall: (String) -> Unit,
    onShowHandoffCard: () -> Unit,
    modifier: Modifier,
) {
    val step = state.step
    val total = SafetyPlanStep.entries.size
    val text = stepText(step)
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LinearProgressIndicator(
            progress = { (state.stepIndex + 1f) / total },
            modifier = Modifier.fillMaxWidth().testTag("planProgress"),
            trackColor = MaterialTheme.colorScheme.primaryContainer,
        )
        Text(stringResource(R.string.safety_plan_step_count, state.stepIndex + 1, total), style = MaterialTheme.typography.labelMedium)
        Text(stringResource(text.title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("planStepTitle"))
        if (state.stepIndex == 0) {
            Text(stringResource(R.string.safety_plan_intro))
            Text(stringResource(R.string.safety_plan_private), style = MaterialTheme.typography.bodySmall)
        }
        Text(stringResource(text.prompt))
        Text(stringResource(text.examples), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        StepFields(state, model, links, onCall)
        PlanMessage(state.message)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (state.stepIndex > 0) {
                OutlinedButton(onClick = model::back, modifier = Modifier.testTag("planBack")) {
                    Text(stringResource(R.string.safety_plan_back))
                }
            }
            Spacer(Modifier.weight(1f))
            val last = state.stepIndex == total - 1
            Button(onClick = if (last) model::finish else model::next, modifier = Modifier.testTag("planNext")) {
                Text(
                    stringResource(
                        when {
                            last -> R.string.safety_plan_finish
                            stepAnswered(state) -> R.string.safety_plan_next
                            else -> R.string.safety_plan_skip
                        },
                    ),
                )
            }
        }
        OutlinedButton(
            onClick = onShowHandoffCard,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("planShowHandoffCard"),
        ) {
            Text(stringResource(R.string.handoff_show_button))
        }
    }
}

private data class StepText(val title: Int, val prompt: Int, val examples: Int)

private fun stepText(step: SafetyPlanStep) = when (step) {
    SafetyPlanStep.WARNING_SIGNS -> StepText(R.string.safety_plan_warning_title, R.string.safety_plan_warning_prompt, R.string.safety_plan_warning_examples)
    SafetyPlanStep.IN_THE_MOMENT -> StepText(R.string.safety_plan_moment_title, R.string.safety_plan_moment_prompt, R.string.safety_plan_moment_examples)
    SafetyPlanStep.SAFE_PLACES -> StepText(R.string.safety_plan_places_title, R.string.safety_plan_places_prompt, R.string.safety_plan_places_examples)
    SafetyPlanStep.PEOPLE -> StepText(R.string.safety_plan_people_title, R.string.safety_plan_people_prompt, R.string.safety_plan_people_examples)
    SafetyPlanStep.SERVICES -> StepText(R.string.safety_plan_services_title, R.string.safety_plan_services_prompt, R.string.safety_plan_services_examples)
    SafetyPlanStep.SAFER -> StepText(R.string.safety_plan_safer_title, R.string.safety_plan_safer_prompt, R.string.safety_plan_safer_examples)
    SafetyPlanStep.REASONS -> StepText(R.string.safety_plan_reasons_title, R.string.safety_plan_reasons_prompt, R.string.safety_plan_reasons_examples)
}

private fun stepAnswered(state: SafetyPlanState): Boolean = with(state.plan) {
    when (state.step) {
        SafetyPlanStep.WARNING_SIGNS -> warningSigns.isNotBlank()
        SafetyPlanStep.IN_THE_MOMENT -> copingSteps.isNotBlank()
        SafetyPlanStep.SAFE_PLACES -> safePlace.isNotBlank() || transport.isNotBlank()
        SafetyPlanStep.PEOPLE -> supportPeople.isNotBlank() || state.contacts.isNotEmpty()
        SafetyPlanStep.SERVICES -> services.isNotBlank()
        SafetyPlanStep.SAFER -> saferSteps.isNotBlank() || dependents.isNotBlank() || checkedItems.isNotEmpty()
        SafetyPlanStep.REASONS -> reasons.isNotBlank() || notes.isNotBlank()
    }
}

@Composable
private fun StepFields(
    state: SafetyPlanState,
    model: SafetyPlanViewModel,
    links: SafetyPlanLinks,
    onCall: (String) -> Unit,
) {
    val plan = state.plan
    @Composable
    fun field(label: Int, value: String, tag: String, change: SafetyPlanEntity.(String) -> SafetyPlanEntity) =
        PreparationField(stringResource(label), value, tag, true) { text -> model.edit { change(text) } }
    when (state.step) {
        SafetyPlanStep.WARNING_SIGNS -> field(R.string.safety_plan_warning_field, plan.warningSigns, "planWarningSigns") { copy(warningSigns = it) }
        SafetyPlanStep.IN_THE_MOMENT -> field(R.string.safety_plan_moment_field, plan.copingSteps, "planCopingSteps") { copy(copingSteps = it) }
        SafetyPlanStep.SAFE_PLACES -> {
            field(R.string.safety_plan_places_field, plan.safePlace, "planSafePlace") { copy(safePlace = it) }
            field(R.string.safety_plan_transport_field, plan.transport, "planTransport") { copy(transport = it) }
        }
        SafetyPlanStep.PEOPLE -> {
            PeopleEditor(state, model, links)
            field(R.string.safety_plan_people_field, plan.supportPeople, "planSupportPeople") { copy(supportPeople = it) }
        }
        SafetyPlanStep.SERVICES -> {
            CrisisLineRows(onCall)
            TextButton(onClick = links.openServices, modifier = Modifier.testTag("planOpenServices")) {
                Text(stringResource(R.string.safety_plan_open_resources))
            }
            field(R.string.safety_plan_services_field, plan.services, "planServices") { copy(services = it) }
        }
        SafetyPlanStep.SAFER -> {
            field(R.string.safety_plan_safer_field, plan.saferSteps, "planSaferSteps") { copy(saferSteps = it) }
            field(R.string.safety_plan_dependents_field, plan.dependents, "planDependents") { copy(dependents = it) }
            Text(stringResource(R.string.safety_plan_checklist_title), style = MaterialTheme.typography.titleMedium)
            safetyChecklist.forEach { (id, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = id in plan.checkedItems,
                        onCheckedChange = { checked ->
                            model.edit { copy(checkedItems = if (checked) checkedItems + id else checkedItems - id) }
                        },
                        modifier = Modifier.testTag("planCheck-$id"),
                    )
                    Text(label)
                }
            }
        }
        SafetyPlanStep.REASONS -> {
            field(R.string.safety_plan_reasons_field, plan.reasons, "planReasons") { copy(reasons = it) }
            field(R.string.safety_plan_notes_field, plan.notes, "planNotes") { copy(notes = it) }
        }
    }
}

@Composable
private fun PlanSafeToStayBadge(state: SafetyPlanState, phone: String) {
    val number = ContactRepository.normalizePhone(phone)
    val contact = state.trusted.singleOrNull { it.phoneE164 == number }
    if (contact?.safeToStay == ca.weeklydeals.app.data.local.entity.SafeToStay.YES) {
        ca.weeklydeals.app.ui.dashboard.SafeToStayBadge(Modifier.testTag("planSafeToStay"))
    }
}

@Composable
private fun PeopleEditor(state: SafetyPlanState, model: SafetyPlanViewModel, links: SafetyPlanLinks) {
    var choosingTrusted by remember { mutableStateOf(false) }
    var confirmingPhone by remember { mutableStateOf(false) }
    state.contacts.forEach { person ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${person.name}: ${person.phone}")
                PlanSafeToStayBadge(state, person.phone)
            }
            TextButton(onClick = { model.removeContact(person.id) }, modifier = Modifier.testTag("planRemove-${person.id}")) {
                Text(stringResource(R.string.safety_plan_remove))
            }
        }
    }
    OutlinedButton(onClick = { choosingTrusted = true }, modifier = Modifier.fillMaxWidth().testTag("planAddTrusted")) {
        Text(stringResource(R.string.safety_plan_add_trusted))
    }
    OutlinedButton(onClick = { confirmingPhone = true }, modifier = Modifier.fillMaxWidth().testTag("planAddPhone")) {
        Text(stringResource(R.string.safety_plan_add_phone))
    }
    if (choosingTrusted) {
        AlertDialog(
            onDismissRequest = { choosingTrusted = false },
            title = { Text(stringResource(R.string.safety_plan_choose_trusted)) },
            text = {
                Column {
                    if (state.availableTrusted.isEmpty()) Text(stringResource(R.string.safety_plan_no_trusted))
                    state.availableTrusted.forEach { person ->
                        TextButton(
                            onClick = {
                                model.addContact(person.name, person.phoneE164)
                                choosingTrusted = false
                            },
                            modifier = Modifier.fillMaxWidth().testTag("planTrusted-${person.id}"),
                        ) { Text(person.name) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { choosingTrusted = false }) { Text(stringResource(R.string.safety_plan_close)) }
            },
        )
    }
    if (confirmingPhone) {
        LeaveAppDialog(R.string.safety_plan_phone_notice_title, R.string.safety_plan_phone_notice_body, "planPhoneContinue", { confirmingPhone = false }) {
            confirmingPhone = false
            links.pickPhoneContact()
        }
    }
}

@Composable
private fun LeaveAppDialog(title: Int, body: Int, tag: String, onDismiss: () -> Unit, onContinue: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(body)) },
        confirmButton = {
            TextButton(onClick = onContinue, modifier = Modifier.testTag(tag)) { Text(stringResource(R.string.safety_plan_continue)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("planNotNow")) { Text(stringResource(R.string.safety_plan_not_now)) }
        },
    )
}

@Composable
private fun CrisisLineRows(onCall: (String) -> Unit) {
    crisisLines.forEach { line ->
        CallRow("${stringResource(line.label)}: ${line.display}", "planCallLine-${line.phone}") { onCall(line.phone) }
    }
}

@Composable
private fun CallRow(label: String, tag: String, onCall: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Button(onClick = onCall, modifier = Modifier.testTag(tag)) { Text(stringResource(R.string.safety_plan_call)) }
    }
}

@Composable
private fun PlanMessage(message: SafetyPlanMessage?) {
    message ?: return
    val saved = message == SafetyPlanMessage.EXPORTED
    Text(
        stringResource(
            when (message) {
                SafetyPlanMessage.SAVE_FAILED -> R.string.safety_plan_save_failed
                SafetyPlanMessage.TOO_LONG -> R.string.safety_plan_too_long
                SafetyPlanMessage.CONTACT_FAILED -> R.string.safety_plan_contact_failed
                SafetyPlanMessage.EXPORTED -> R.string.safety_plan_exported
                SafetyPlanMessage.EXPORT_FAILED -> R.string.safety_plan_export_failed
            },
        ),
        color = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag("planMessage"),
    )
}

/** What the Safety Plan tile on the home screen opens once the plan is finished (52.4). */
@Composable
private fun MyPlanScreen(
    state: SafetyPlanState,
    sections: List<PlanSection>,
    model: SafetyPlanViewModel,
    links: SafetyPlanLinks,
    onCall: (String) -> Unit,
    onShowHandoffCard: () -> Unit,
    modifier: Modifier,
) {
    var confirmingExport by remember { mutableStateOf(false) }
    var inlineBrowserUrl by remember { mutableStateOf<String?>(null) }
    val localPrivateBrowser = ca.weeklydeals.app.ui.resources.LocalPrivateBrowser.current
    val people = stringResource(R.string.safety_plan_people_title)
    val services = stringResource(R.string.safety_plan_services_title)
    inlineBrowserUrl?.let { url ->
        ca.weeklydeals.app.ui.resources.PrivateBrowserScreen(
            url = url,
            onClose = { inlineBrowserUrl = null },
            modifier = modifier,
        )
        return
    }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.safety_plan_my_plan), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("myPlanTitle"))
        Text(stringResource(R.string.safety_plan_call_notice), style = MaterialTheme.typography.bodySmall)
        PlanMessage(state.message)
        state.contacts.forEach { person ->
            CallRow("${person.name}: ${person.phone}", "planCall-${person.id}") { onCall(person.phone) }
            PlanSafeToStayBadge(state, person.phone)
        }
        CrisisLineRows(onCall)
        HorizontalDivider()
        sections.filter { it.title != services }.forEach { section ->
            // Saved people already have Call buttons above, so only their notes repeat here.
            val lines = if (section.title == people) listOf(state.plan.supportPeople).filter(String::isNotBlank) else section.lines
            if (lines.isNotEmpty()) Text(section.title, style = MaterialTheme.typography.titleMedium)
            lines.forEach { Text(it) }
        }
        if (state.plan.services.isNotBlank()) {
            Text(services, style = MaterialTheme.typography.titleMedium)
            Text(state.plan.services)
        }
        Button(onClick = { model.startEditing() }, modifier = Modifier.fillMaxWidth().testTag("planEdit")) {
            Text(stringResource(R.string.safety_plan_edit))
        }
        OutlinedButton(
            onClick = onShowHandoffCard,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("planShowHandoffCard"),
        ) {
            Text(stringResource(R.string.handoff_show_button))
        }
        OutlinedButton(onClick = { confirmingExport = true }, modifier = Modifier.fillMaxWidth().testTag("planExport")) {
            Text(stringResource(R.string.safety_plan_export))
        }
        Text(stringResource(R.string.safety_plan_sources))
        planSources.forEach { (label, url) ->
            ResourceLinks.privateWebsiteUrl(url)?.let { safeUrl ->
                TextButton(onClick = {
                    if (localPrivateBrowser != null) localPrivateBrowser(safeUrl)
                    else inlineBrowserUrl = safeUrl
                }) { Text(label) }
            }
        }
    }
    if (confirmingExport) {
        LeaveAppDialog(R.string.safety_plan_export_title, R.string.safety_plan_export_body, "planExportContinue", { confirmingExport = false }) {
            confirmingExport = false
            links.chooseExportFile()
        }
    }
}
