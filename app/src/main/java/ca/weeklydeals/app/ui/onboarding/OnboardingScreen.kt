package ca.weeklydeals.app.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.components.QuickExitButton
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText

private val MinTouch = 48.dp

/** Checkbox label for each key in `OnboardingDocuments`, in the same order. */
internal val DOCUMENT_LABELS: List<Pair<String, Int>> = listOf(
    "id" to R.string.onboarding_doc_id,
    "health_card" to R.string.onboarding_doc_health_card,
    "birth_certificates" to R.string.onboarding_doc_birth_certificates,
    "custody" to R.string.onboarding_doc_custody,
    "protection_order" to R.string.onboarding_doc_protection_order,
    "immigration" to R.string.onboarding_doc_immigration,
    "bank" to R.string.onboarding_doc_bank,
    "medical" to R.string.onboarding_doc_medical,
    "lease" to R.string.onboarding_doc_lease,
)

/** Callbacks for [OnboardingScreen], grouped to keep the signature readable. */
data class OnboardingActions(
    val onSituationChanged: (String) -> Unit = {},
    val onDocumentToggled: (String) -> Unit = {},
    val onDocumentNotesChanged: (String) -> Unit = {},
    val onContactNameChanged: (String) -> Unit = {},
    val onContactPhoneChanged: (String) -> Unit = {},
    val onContactRelationshipChanged: (String) -> Unit = {},
    val onAddContact: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onSkip: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onSaveForLater: () -> Unit = {},
    val onFinish: () -> Unit = {},
    val onQuickExit: () -> Unit = {},
)

/** The guided setup (56.1, 56.2): one screen per step, with Quick Exit like every private screen. */
@Composable
fun OnboardingScreen(state: OnboardingUiState, actions: OnboardingActions, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("onboardingScreen"),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.onboarding_title),
                style = MaterialTheme.typography.headlineSmall,
                color = DealsGreen,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            QuickExitButton(onClick = actions.onQuickExit)
        }
        if (state.step != OnboardingStep.Done) {
            Text(
                stringResource(R.string.onboarding_step_of, state.stepNumber, OnboardingUiState.QUESTION_STEPS),
                style = MaterialTheme.typography.labelLarge,
                color = DealsMuted,
                modifier = Modifier.padding(start = 24.dp, top = 8.dp).testTag("onboardingStepNumber"),
            )
            LinearProgressIndicator(
                progress = { state.stepNumber.toFloat() / OnboardingUiState.QUESTION_STEPS },
                color = DealsGreen,
                trackColor = DealsSoftGreen,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (state.step) {
                OnboardingStep.Situation -> SituationStep(state, actions)
                OnboardingStep.Documents -> DocumentsStep(state, actions)
                OnboardingStep.Contacts -> ContactsStep(state, actions)
                OnboardingStep.Done -> DoneStep(state)
            }
            state.message?.let {
                Text(
                    it.asString(),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        StepButtons(state, actions)
    }
}

@Composable
private fun StepIntro(title: Int, body: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.titleLarge, color = DealsText, modifier = Modifier.semantics { heading() })
    Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = DealsText)
    Text(stringResource(R.string.onboarding_private_note), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
}

@Composable
private fun SituationStep(state: OnboardingUiState, actions: OnboardingActions) {
    StepIntro(R.string.onboarding_situation_title, R.string.onboarding_situation_body)
    OutlinedTextField(
        value = state.situation,
        onValueChange = actions.onSituationChanged,
        label = { Text(stringResource(R.string.onboarding_situation_label)) },
        minLines = 4,
        modifier = Modifier.fillMaxWidth().testTag("onboardingSituation"),
    )
}

@Composable
private fun DocumentsStep(state: OnboardingUiState, actions: OnboardingActions) {
    StepIntro(R.string.onboarding_documents_title, R.string.onboarding_documents_body)
    DOCUMENT_LABELS.forEach { (key, label) ->
        val checked = key in state.checkedDocuments
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = MinTouch)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = { actions.onDocumentToggled(key) })
                .testTag("onboardingDoc-$key"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = null)
            Text(stringResource(label), color = DealsText, modifier = Modifier.padding(start = 8.dp))
        }
    }
    OutlinedTextField(
        value = state.documentNotes,
        onValueChange = actions.onDocumentNotesChanged,
        label = { Text(stringResource(R.string.onboarding_documents_notes)) },
        minLines = 2,
        modifier = Modifier.fillMaxWidth().testTag("onboardingDocumentNotes"),
    )
}

@Composable
private fun ContactsStep(state: OnboardingUiState, actions: OnboardingActions) {
    StepIntro(R.string.onboarding_contacts_title, R.string.onboarding_contacts_body)
    if (state.contactNames.isNotEmpty()) {
        Text(stringResource(R.string.onboarding_contacts_saved), style = MaterialTheme.typography.titleSmall, color = DealsText)
        state.contactNames.forEach { name ->
            Text("• $name", color = DealsText, modifier = Modifier.testTag("onboardingContactSaved"))
        }
    }
    if (state.canAddContact) {
        OutlinedTextField(
            value = state.contactName,
            onValueChange = actions.onContactNameChanged,
            label = { Text(stringResource(R.string.onboarding_contact_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("onboardingContactName"),
        )
        OutlinedTextField(
            value = state.contactPhone,
            onValueChange = actions.onContactPhoneChanged,
            label = { Text(stringResource(R.string.onboarding_contact_phone)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth().testTag("onboardingContactPhone"),
        )
        OutlinedTextField(
            value = state.contactRelationship,
            onValueChange = actions.onContactRelationshipChanged,
            label = { Text(stringResource(R.string.onboarding_contact_relationship)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("onboardingContactRelationship"),
        )
        state.contactError?.let {
            Text(it.asString(), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("onboardingContactError"))
        }
        OutlinedButton(
            onClick = actions.onAddContact,
            enabled = !state.addingContact,
            modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch).testTag("onboardingAddContact"),
        ) { Text(stringResource(R.string.onboarding_contact_add), color = DealsGreen) }
    } else {
        Text(stringResource(R.string.onboarding_contacts_more_later), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
    }
}

@Composable
private fun DoneStep(state: OnboardingUiState) {
    Text(
        stringResource(R.string.onboarding_done_title),
        style = MaterialTheme.typography.titleLarge,
        color = DealsText,
        modifier = Modifier.semantics { heading() }.testTag("onboardingDone"),
    )
    Text(stringResource(R.string.onboarding_done_body), color = DealsText)
    Text(
        stringResource(
            R.string.onboarding_done_summary,
            state.checkedDocuments.size,
            state.contactNames.size,
        ),
        color = DealsText,
    )
}

@Composable
private fun StepButtons(state: OnboardingUiState, actions: OnboardingActions) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (state.step == OnboardingStep.Done) {
            Button(
                onClick = actions.onFinish,
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch).testTag("onboardingFinish"),
            ) { Text(stringResource(R.string.onboarding_finish)) }
            TextButton(onClick = actions.onBack, modifier = Modifier.heightIn(min = MinTouch)) {
                Text(stringResource(R.string.onboarding_back), color = DealsGreen)
            }
            return
        }
        Button(
            onClick = actions.onNext,
            colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch).testTag("onboardingNext"),
        ) { Text(stringResource(R.string.onboarding_next)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (state.step != OnboardingStep.Situation) {
                TextButton(onClick = actions.onBack, modifier = Modifier.heightIn(min = MinTouch).testTag("onboardingBack")) {
                    Text(stringResource(R.string.onboarding_back), color = DealsGreen)
                }
            }
            TextButton(onClick = actions.onSkip, modifier = Modifier.heightIn(min = MinTouch).testTag("onboardingSkip")) {
                Text(stringResource(R.string.onboarding_skip), color = DealsGreen)
            }
            TextButton(onClick = actions.onSaveForLater, modifier = Modifier.heightIn(min = MinTouch).testTag("onboardingSaveForLater")) {
                Text(stringResource(R.string.onboarding_save_for_later), color = DealsGreen)
            }
        }
    }
}

/** The home screen card while setup is saved for later. */
@Composable
fun OnboardingResumeCard(state: OnboardingUiState, onContinue: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .background(DealsSoftGreen, RoundedCornerShape(12.dp))
            .padding(16.dp)
            .testTag("onboardingResumeCard"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.onboarding_resume_title), style = MaterialTheme.typography.titleMedium, color = DealsText)
        Text(
            stringResource(R.string.onboarding_step_of, state.stepNumber, OnboardingUiState.QUESTION_STEPS),
            style = MaterialTheme.typography.bodySmall,
            color = DealsText,
        )
        Button(
            onClick = onContinue,
            colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            modifier = Modifier.heightIn(min = MinTouch).testTag("onboardingContinue"),
        ) { Text(stringResource(R.string.onboarding_resume_continue)) }
    }
}
