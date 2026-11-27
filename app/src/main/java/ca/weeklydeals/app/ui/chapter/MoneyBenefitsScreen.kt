package ca.weeklydeals.app.ui.chapter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.chapter.ChapterState
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import kotlin.math.roundToLong

internal val moneyChecklistItems = listOf(
    ChapterChecklistItem("money_id", R.string.chapter_money_check_id),
    ChapterChecklistItem("money_sin", R.string.chapter_money_check_sin),
    ChapterChecklistItem("money_health", R.string.chapter_money_check_health),
    ChapterChecklistItem("money_bank_cards", R.string.chapter_money_check_bank_cards),
    ChapterChecklistItem("money_lease", R.string.chapter_money_check_lease),
    ChapterChecklistItem("money_immigration", R.string.chapter_money_check_immigration),
    ChapterChecklistItem("money_prescriptions", R.string.chapter_money_check_prescriptions),
    ChapterChecklistItem("money_income", R.string.chapter_money_check_income),
    ChapterChecklistItem("money_own_bank", R.string.chapter_money_check_own_bank),
    ChapterChecklistItem("money_credit_alert", R.string.chapter_money_check_credit_alert),
)

@Composable
internal fun MoneyBenefitsScreen(
    state: ChapterState,
    onToggleChecklist: (String) -> Unit,
    onSaveSavingsGoal: (goalCents: Long, savedCents: Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var goalInput by remember(state.savingsGoal.goalCents) {
        mutableStateOf(formatDollarsInput(state.savingsGoal.goalCents))
    }
    var savedInput by remember(state.savingsGoal.savedCents) {
        mutableStateOf(formatDollarsInput(state.savingsGoal.savedCents))
    }
    var savedConfirmation by remember { mutableStateOf(false) }

    ChapterModuleScaffold(
        titleRes = R.string.chapter_money_title,
        introRes = R.string.chapter_money_intro,
        onBack = onBack,
        modifier = modifier,
    ) {
        item(key = "escaping_abuse") {
            ChapterInfoCard(
                titleRes = R.string.chapter_money_eab_title,
                bodyRes = R.string.chapter_money_eab_body,
                actions = listOf(
                    ChapterActionLink(
                        labelRes = R.string.chapter_money_eab_call_day,
                        phone = "1-877-644-9992",
                    ),
                    ChapterActionLink(
                        labelRes = R.string.chapter_money_eab_call_after,
                        phone = "1-866-644-5135",
                    ),
                    ChapterActionLink(
                        labelRes = R.string.chapter_money_eab_open,
                        url = "https://www.alberta.ca/family-violence-costs-leave",
                    ),
                ),
            )
        }

        item(key = "housing_benefit") {
            ChapterInfoCard(
                titleRes = R.string.chapter_money_hb_title,
                bodyRes = R.string.chapter_money_hb_body,
                actions = listOf(
                    ChapterActionLink(
                        labelRes = R.string.chapter_money_hb_open,
                        url = "https://www.alberta.ca/housing-supports-for-survivors-of-gender-based-violence",
                    ),
                ),
            )
        }

        item(key = "other_benefits") {
            ChapterInfoCard(
                titleRes = R.string.chapter_money_other_title,
                bodyRes = R.string.chapter_money_other_body,
            )
        }

        item(key = "money_checklist") {
            ChapterChecklistCard(
                titleRes = R.string.chapter_money_checklist_title,
                items = moneyChecklistItems,
                checkedIds = state.checkedIds,
                onToggle = onToggleChecklist,
            )
        }

        item(key = "savings_goal") {
            val goal = state.savingsGoal.goalCents
            val saved = state.savingsGoal.savedCents
            val progress = if (goal > 0L) (saved.toFloat() / goal.toFloat()).coerceIn(0f, 1f) else 0f
            ChapterCard {
                Text(
                    text = stringResource(R.string.chapter_money_savings_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = DealsGreen,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.chapter_money_savings_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsMuted,
                )
                if (goal > 0L) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = DealsGreen,
                    )
                    Text(
                        text = stringResource(
                            R.string.chapter_money_savings_progress,
                            formatDollarsDisplay(saved),
                            formatDollarsDisplay(goal),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DealsText,
                        modifier = Modifier.testTag("chapterSavingsSummary"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = savedInput,
                        onValueChange = { savedInput = it.take(12); savedConfirmation = false },
                        label = { Text(stringResource(R.string.chapter_money_savings_saved_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("chapterSavingsSavedInput"),
                    )
                    OutlinedTextField(
                        value = goalInput,
                        onValueChange = { goalInput = it.take(12); savedConfirmation = false },
                        label = { Text(stringResource(R.string.chapter_money_savings_goal_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("chapterSavingsGoalInput"),
                    )
                }
                Button(
                    onClick = {
                        onSaveSavingsGoal(
                            parseDollarsToCents(goalInput),
                            parseDollarsToCents(savedInput),
                        )
                        savedConfirmation = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("chapterSavingsSaveButton"),
                ) {
                    Text(stringResource(R.string.chapter_money_savings_save))
                }
                if (savedConfirmation) {
                    Text(
                        text = stringResource(R.string.chapter_money_savings_saved_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsGreen,
                    )
                }
            }
        }
    }
}

internal fun parseDollarsToCents(raw: String): Long {
    val cleaned = raw.trim().replace(",", "").replace("$", "")
    val value = cleaned.toDoubleOrNull() ?: return 0L
    if (!value.isFinite() || value <= 0.0) return 0L
    return (value * 100.0).roundToLong()
}

private fun formatDollarsInput(cents: Long): String {
    if (cents <= 0L) return ""
    return if (cents % 100L == 0L) (cents / 100L).toString() else String.format("%.2f", cents / 100.0)
}

private fun formatDollarsDisplay(cents: Long): String =
    String.format("$%.2f", cents / 100.0)
