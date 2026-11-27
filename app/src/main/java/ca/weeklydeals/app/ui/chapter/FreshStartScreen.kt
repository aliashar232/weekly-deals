package ca.weeklydeals.app.ui.chapter

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.chapter.ChapterRepository
import ca.weeklydeals.app.data.chapter.ChapterState
import ca.weeklydeals.app.data.chapter.WellbeingCheckIn
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsPanel
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText

internal val freshDigitalChecklistItems = listOf(
    ChapterChecklistItem("fresh_email_phone", R.string.chapter_fresh_check_email_phone),
    ChapterChecklistItem("fresh_passwords", R.string.chapter_fresh_check_passwords),
    ChapterChecklistItem("fresh_devices", R.string.chapter_fresh_check_devices),
    ChapterChecklistItem("fresh_apps", R.string.chapter_fresh_check_apps),
    ChapterChecklistItem("fresh_sim", R.string.chapter_fresh_check_sim),
)

internal val warriorsIntakeItems = listOf(
    ChapterChecklistItem("intake_housing", R.string.chapter_fresh_intake_housing),
    ChapterChecklistItem("intake_protection", R.string.chapter_fresh_intake_protection),
    ChapterChecklistItem("intake_court", R.string.chapter_fresh_intake_court),
    ChapterChecklistItem("intake_money", R.string.chapter_fresh_intake_money),
)

@Composable
internal fun FreshStartScreen(
    state: ChapterState,
    recentWellbeing: List<WellbeingCheckIn>,
    onToggleChecklist: (String) -> Unit,
    onRecordWellbeing: (mood: Int, note: String) -> Unit,
    onAddGoal: (String) -> Boolean,
    onToggleGoal: (String) -> Unit,
    onRemoveGoal: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedMood by remember { mutableIntStateOf(3) }
    var wellbeingNote by remember { mutableStateOf("") }
    var wellbeingSaved by remember { mutableStateOf(false) }
    var goalDraft by remember { mutableStateOf("") }

    ChapterModuleScaffold(
        titleRes = R.string.chapter_fresh_title,
        introRes = R.string.chapter_fresh_intro,
        onBack = onBack,
        modifier = modifier,
    ) {
        item(key = "warriors_way_forward") {
            ChapterCard(highlighted = true, modifier = Modifier.testTag("warriorsCard")) {
                Text(
                    text = stringResource(R.string.chapter_fresh_warriors_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = DealsGreen,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.chapter_fresh_warriors_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsText,
                )
                Text(
                    text = stringResource(R.string.chapter_fresh_intake_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = DealsGreen,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.chapter_fresh_intake_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsMuted,
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    warriorsIntakeItems.forEach { item ->
                        val checked = item.id in state.checkedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Checkbox) { onToggleChecklist(item.id) }
                                .padding(vertical = 4.dp)
                                .testTag("chapterCheck_${item.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(checkedColor = DealsGreen),
                            )
                            Text(
                                text = stringResource(item.labelRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (checked) DealsMuted else DealsText,
                                modifier = Modifier.padding(start = 10.dp),
                            )
                        }
                    }
                }
            }
        }

        item(key = "digital_fresh_start") {
            ChapterChecklistCard(
                titleRes = R.string.chapter_fresh_digital_title,
                items = freshDigitalChecklistItems,
                checkedIds = state.checkedIds,
                onToggle = onToggleChecklist,
            )
        }

        item(key = "wellbeing_checkin") {
            ChapterCard {
                Text(
                    text = stringResource(R.string.chapter_fresh_wellbeing_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = DealsGreen,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.chapter_fresh_wellbeing_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsMuted,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (1..5).forEach { score ->
                        val selected = selectedMood == score
                        if (selected) {
                            Button(
                                onClick = { selectedMood = score; wellbeingSaved = false },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("wellbeingMood_$score"),
                            ) {
                                Text(score.toString())
                            }
                        } else {
                            OutlinedButton(
                                onClick = { selectedMood = score; wellbeingSaved = false },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("wellbeingMood_$score"),
                            ) {
                                Text(score.toString())
                            }
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.chapter_fresh_wellbeing_scale_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = DealsMuted,
                )
                OutlinedTextField(
                    value = wellbeingNote,
                    onValueChange = { wellbeingNote = it.take(240); wellbeingSaved = false },
                    label = { Text(stringResource(R.string.chapter_fresh_wellbeing_note_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("wellbeingNoteInput"),
                )
                Button(
                    onClick = {
                        onRecordWellbeing(selectedMood, wellbeingNote)
                        wellbeingNote = ""
                        wellbeingSaved = true
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("wellbeingSaveButton"),
                ) {
                    Text(stringResource(R.string.chapter_fresh_wellbeing_save))
                }
                if (wellbeingSaved) {
                    Text(
                        text = stringResource(R.string.chapter_fresh_wellbeing_saved),
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsGreen,
                    )
                }
                Text(
                    text = stringResource(R.string.chapter_fresh_wellbeing_recent_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = DealsGreen,
                    fontWeight = FontWeight.SemiBold,
                )
                if (recentWellbeing.isEmpty()) {
                    Text(
                        text = stringResource(R.string.chapter_fresh_wellbeing_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsMuted,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        recentWellbeing.forEach { entry ->
                            Surface(
                                color = DealsSoftGreen.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, DealsBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = entry.date,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = DealsMuted,
                                        )
                                        Text(
                                            text = stringResource(R.string.chapter_fresh_wellbeing_score, entry.mood),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = DealsGreen,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    if (entry.note.isNotBlank()) {
                                        Text(
                                            text = entry.note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DealsText,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "personal_goals") {
            ChapterCard {
                Text(
                    text = stringResource(R.string.chapter_fresh_goals_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = DealsGreen,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.chapter_fresh_goals_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsMuted,
                )
                if (state.personalGoals.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.personalGoals.forEach { goal ->
                            Surface(
                                color = DealsPanel,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, DealsBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable(role = Role.Checkbox) { onToggleGoal(goal.id) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                        .testTag("personalGoal_${goal.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = goal.done,
                                        onCheckedChange = null,
                                        colors = CheckboxDefaults.colors(checkedColor = DealsGreen),
                                    )
                                    Text(
                                        text = goal.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (goal.done) DealsMuted else DealsText,
                                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                                    )
                                    TextButton(
                                        onClick = { onRemoveGoal(goal.id) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(stringResource(R.string.chapter_fresh_goal_remove))
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.personalGoals.size < ChapterRepository.MAX_PERSONAL_GOALS) {
                    OutlinedTextField(
                        value = goalDraft,
                        onValueChange = { goalDraft = it.take(120) },
                        label = { Text(stringResource(R.string.chapter_fresh_goal_input_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("personalGoalInput"),
                    )
                    Button(
                        onClick = {
                            if (onAddGoal(goalDraft)) {
                                goalDraft = ""
                            }
                        },
                        enabled = goalDraft.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("personalGoalAddButton"),
                    ) {
                        Text(stringResource(R.string.chapter_fresh_goal_add))
                    }
                } else {
                    Text(
                        text = stringResource(R.string.chapter_fresh_goals_limit),
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsMuted,
                    )
                }
            }
        }

        item(key = "counselling_support") {
            ChapterInfoCard(
                titleRes = R.string.chapter_fresh_support_title,
                bodyRes = R.string.chapter_fresh_support_body,
                actions = listOf(
                    ChapterActionLink(
                        labelRes = R.string.chapter_fresh_sace_call,
                        phone = "780-423-4121",
                    ),
                    ChapterActionLink(
                        labelRes = R.string.chapter_fresh_distress_call,
                        phone = "780-482-4357",
                    ),
                    ChapterActionLink(
                        labelRes = R.string.chapter_fresh_acws_call,
                        phone = "1-866-331-3933",
                    ),
                ),
            )
        }
    }
}
