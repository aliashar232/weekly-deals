package ca.weeklydeals.app.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.checkin.Answer
import ca.weeklydeals.app.data.checkin.Intake
import ca.weeklydeals.app.data.checkin.IntakeStatus
import ca.weeklydeals.app.data.checkin.SafeContact
import ca.weeklydeals.app.data.checkin.Tier
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsDanger
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsOnWarning
import ca.weeklydeals.app.ui.theme.DealsPanel
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.DealsWarning
import ca.weeklydeals.app.ui.theme.DealsWarningBorder

data class IntakeQueueActions(
    val onSelect: (String?) -> Unit = {},
    val onClaim: (String) -> Unit = {},
    val onMarkContacted: (String) -> Unit = {},
    val onClose: (String) -> Unit = {},
    val onRaiseTier: (String, Tier) -> Unit = { _, _ -> },
    val onRetry: () -> Unit = {},
    val onDismissMessage: () -> Unit = {},
)

/**
 * The Check-ins tab (#128): urgent check-ins first, the safe-contact rule shown before any
 * action. Only check-in answers are shown; the survivor's journal never reaches staff.
 */
@Composable
fun IntakeQueueTab(
    state: IntakeQueueUiState,
    now: Long,
    staffId: String,
    staffNames: Map<String, String>,
    actions: IntakeQueueActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().testTag("intakeQueue")) {
        if (state.sample) {
            Text(
                stringResource(R.string.intake_sample_banner),
                color = DealsOnWarning,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth()
                    .background(DealsWarning)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("intakeSampleBanner"),
            )
        }
        state.message?.let { message ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(message.asString(), color = DealsText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).testTag("intakeMessage"))
                TextButton(onClick = actions.onDismissMessage) { Text(stringResource(R.string.admin_ok), color = DealsGreen) }
            }
        }
        val selected = state.selected
        when {
            state.loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = DealsGreen)
            }
            state.loadError -> Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.intake_load_failed), color = DealsText, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = actions.onRetry, modifier = Modifier.testTag("intakeRetry")) { Text(stringResource(R.string.admin_retry), color = DealsGreen) }
            }
            selected != null -> IntakeDetail(selected, state.busy, now, staffId, staffNames, actions)
            state.intakes.isEmpty() -> Text(
                stringResource(R.string.intake_empty),
                color = DealsMuted,
                modifier = Modifier.padding(24.dp).testTag("intakeEmpty"),
            )
            else -> LazyColumn(Modifier.fillMaxSize().testTag("intakeList")) {
                items(state.intakes, key = { it.id }) { intake ->
                    IntakeRow(intake, now, staffId, staffNames) { actions.onSelect(intake.id) }
                    HorizontalDivider(color = DealsBorder)
                }
            }
        }
    }
}

@Composable
private fun IntakeRow(intake: Intake, now: Long, staffId: String, staffNames: Map<String, String>, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("intakeRow_${intake.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TierChip(intake.ruleResult.tier)
            Text(AdminFormat.relative(intake.createdAt, now).asString(), color = DealsMuted, style = MaterialTheme.typography.bodySmall)
            Text(
                statusLine(intake, staffId, staffNames),
                color = DealsMuted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
        }
        Text(rulesLine(intake.ruleResult.triggeredRules), color = DealsText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(contactLine(intake.safeContact), color = DealsText, style = MaterialTheme.typography.bodySmall)
        if (IntakeQueueViewModel.isOverdue(intake, now)) {
            Text(
                stringResource(R.string.intake_overdue),
                color = DealsDanger,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("intakeOverdue_${intake.id}"),
            )
        }
    }
}

@Composable
private fun IntakeDetail(
    intake: Intake,
    busy: Boolean,
    now: Long,
    staffId: String,
    staffNames: Map<String, String>,
    actions: IntakeQueueActions,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("intakeDetail"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = { actions.onSelect(null) }, modifier = Modifier.testTag("intakeBack")) {
            Text(stringResource(R.string.intake_back), color = DealsGreen)
        }
        // The safe-contact rule comes before every action, in large text.
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("intakeSafeContact"),
            shape = RoundedCornerShape(12.dp),
            color = if (intake.safeContact.mode == SafeContact.Mode.NONE) DealsWarning else DealsSoftGreen,
            border = BorderStroke(1.dp, if (intake.safeContact.mode == SafeContact.Mode.NONE) DealsWarningBorder else DealsBorder),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.intake_safe_contact_heading), color = DealsMuted, style = MaterialTheme.typography.labelLarge)
                Text(contactLine(intake.safeContact), color = DealsText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TierChip(intake.ruleResult.tier)
            Text(stringResource(R.string.intake_received, AdminFormat.absolute(intake.createdAt)), color = DealsMuted, style = MaterialTheme.typography.bodySmall)
        }
        Text(statusLine(intake, staffId, staffNames), color = DealsText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("intakeStatus"))
        Text(rulesLine(intake.ruleResult.triggeredRules), color = DealsText, style = MaterialTheme.typography.bodyMedium)
        if (IntakeQueueViewModel.isOverdue(intake, now)) {
            Text(stringResource(R.string.intake_overdue), color = DealsDanger, fontWeight = FontWeight.Bold)
        }
        if (intake.status == IntakeStatus.NEW) {
            Button(
                onClick = { actions.onClaim(intake.id) },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("intakeClaim"),
            ) { Text(stringResource(R.string.intake_claim)) }
        }
        if (intake.status == IntakeStatus.CLAIMED) {
            Button(
                onClick = { actions.onMarkContacted(intake.id) },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("intakeContacted"),
            ) { Text(stringResource(R.string.intake_mark_contacted)) }
        }
        if (intake.status != IntakeStatus.CLOSED) {
            OutlinedButton(
                onClick = { actions.onClose(intake.id) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("intakeClose"),
            ) { Text(stringResource(R.string.intake_close)) }
        }
        IntakeQueueViewModel.higherTiers(intake.ruleResult.tier).forEach { tier ->
            OutlinedButton(
                onClick = { actions.onRaiseTier(intake.id, tier) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("intakeRaise_${tier.name}"),
            ) { Text(stringResource(R.string.intake_raise_to, stringResource(tier.labelRes()))) }
        }
        Text(
            stringResource(R.string.intake_answers_heading),
            color = DealsText,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp).semantics { heading() },
        )
        Surface(shape = RoundedCornerShape(12.dp), color = DealsPanel, border = BorderStroke(1.dp, DealsBorder)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                questionTopics.forEachIndexed { index, topic ->
                    val answer = intake.answers[index + 1]
                    Row(Modifier.fillMaxWidth().testTag("intakeAnswer_${index + 1}")) {
                        Text("Q${index + 1} · " + stringResource(topic), color = DealsText, modifier = Modifier.weight(1f))
                        Text(
                            stringResource(answer.labelRes()),
                            color = if (answer == Answer.YES) DealsDanger else DealsMuted,
                            fontWeight = if (answer == Answer.YES) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TierChip(tier: Tier) {
    val (background, text) = when (tier) {
        Tier.URGENT -> DealsDanger to Color.White
        Tier.PRIORITY -> DealsWarning to DealsOnWarning
        Tier.STANDARD -> DealsSoftGreen to DealsGreen
    }
    Surface(shape = RoundedCornerShape(50), color = background) {
        Text(
            stringResource(tier.labelRes()),
            color = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp).testTag("intakeTier_${tier.name}"),
        )
    }
}

@Composable
private fun statusLine(intake: Intake, staffId: String, staffNames: Map<String, String>): String {
    val status = stringResource(
        when (intake.status) {
            IntakeStatus.NEW -> R.string.intake_status_new
            IntakeStatus.CLAIMED -> R.string.intake_status_claimed
            IntakeStatus.CONTACTED -> R.string.intake_status_contacted
            IntakeStatus.CLOSED -> R.string.intake_status_closed
        },
    )
    val claimedBy = intake.claimedBy ?: return status
    val who = if (claimedBy == staffId) stringResource(R.string.intake_claimed_by_you) else stringResource(R.string.intake_claimed_by, staffNames[claimedBy] ?: claimedBy.take(6))
    return if (intake.status == IntakeStatus.CLAIMED) who else "$status · $who"
}

@Composable
private fun rulesLine(rules: List<String>): String {
    if (rules.isEmpty()) return stringResource(R.string.intake_no_rules)
    return rules.map { rule -> ruleLabels[rule]?.let { stringResource(it) } ?: rule }.joinToString(", ")
}

@Composable
private fun contactLine(contact: SafeContact): String = when (contact.mode) {
    SafeContact.Mode.NONE -> stringResource(R.string.intake_contact_none)
    SafeContact.Mode.CODE_WORD -> stringResource(R.string.intake_contact_code, contact.codeWord.orEmpty())
    SafeContact.Mode.CALL_TEXT -> {
        val phone = contact.phone?.takeIf { it.isNotBlank() }
        val times = contact.safeTimes?.takeIf { it.isNotBlank() }
        when {
            phone == null -> stringResource(R.string.intake_contact_call_unknown)
            times == null -> stringResource(R.string.intake_contact_call, phone)
            else -> stringResource(R.string.intake_contact_call_times, phone, times)
        }
    }
}

private val ruleLabels = mapOf(
    "R1" to R.string.intake_rule_r1,
    "R2" to R.string.intake_rule_r2,
    "R3" to R.string.intake_rule_r3,
    "R4" to R.string.intake_rule_r4,
    "R5" to R.string.intake_rule_r5,
    "R6" to R.string.intake_rule_r6,
)

private val questionTopics = listOf(
    R.string.intake_q1, R.string.intake_q2, R.string.intake_q3, R.string.intake_q4, R.string.intake_q5,
    R.string.intake_q6, R.string.intake_q7, R.string.intake_q8, R.string.intake_q9, R.string.intake_q10,
)

private fun Tier.labelRes(): Int = when (this) {
    Tier.URGENT -> R.string.intake_tier_urgent
    Tier.PRIORITY -> R.string.intake_tier_priority
    Tier.STANDARD -> R.string.intake_tier_standard
}

private fun Answer?.labelRes(): Int = when (this) {
    Answer.YES -> R.string.intake_answer_yes
    Answer.NO -> R.string.intake_answer_no
    Answer.UNSURE -> R.string.intake_answer_unsure
    Answer.SKIP -> R.string.intake_answer_skip
    null -> R.string.intake_answer_missing
}
