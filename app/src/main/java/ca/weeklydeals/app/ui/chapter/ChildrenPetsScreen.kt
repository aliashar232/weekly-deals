package ca.weeklydeals.app.ui.chapter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.chapter.ChapterRepository
import ca.weeklydeals.app.data.chapter.ChapterState
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText

internal val childrenChecklistItems = listOf(
    ChapterChecklistItem("children_pickup", R.string.chapter_children_check_pickup),
    ChapterChecklistItem("children_orders", R.string.chapter_children_check_orders),
    ChapterChecklistItem("children_id_meds", R.string.chapter_children_check_id_meds),
    ChapterChecklistItem("children_safe_word", R.string.chapter_children_check_safe_word),
)

internal val petsChecklistItems = listOf(
    ChapterChecklistItem("pets_records", R.string.chapter_pets_check_records),
    ChapterChecklistItem("pets_vaccines", R.string.chapter_pets_check_vaccines),
    ChapterChecklistItem("pets_ownership", R.string.chapter_pets_check_ownership),
    ChapterChecklistItem("pets_supplies", R.string.chapter_pets_check_supplies),
)

@Composable
internal fun ChildrenPetsScreen(
    state: ChapterState,
    onToggleChecklist: (String) -> Unit,
    onSaveSafeWord: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var safeWordDraft by remember(state.childSafeWord) { mutableStateOf(state.childSafeWord) }
    var safeWordSaved by remember { mutableStateOf(false) }

    ChapterModuleScaffold(
        titleRes = R.string.chapter_children_title,
        introRes = R.string.chapter_children_intro,
        onBack = onBack,
        modifier = modifier,
    ) {
        item(key = "children_checklist") {
            ChapterChecklistCard(
                titleRes = R.string.chapter_children_checklist_title,
                subtitleRes = R.string.chapter_children_checklist_subtitle,
                items = childrenChecklistItems,
                checkedIds = state.checkedIds,
                onToggle = onToggleChecklist,
            )
        }

        item(key = "child_safe_word") {
            ChapterCard(highlighted = true) {
                Text(
                    text = stringResource(R.string.chapter_children_safe_word_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = DealsGreen,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.chapter_children_safe_word_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsMuted,
                )
                OutlinedTextField(
                    value = safeWordDraft,
                    onValueChange = {
                        safeWordDraft = it.take(ChapterRepository.MAX_SAFE_WORD_LENGTH)
                        safeWordSaved = false
                    },
                    label = { Text(stringResource(R.string.chapter_children_safe_word_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("childSafeWordInput"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            onSaveSafeWord(safeWordDraft)
                            safeWordSaved = true
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("childSafeWordSaveButton"),
                    ) {
                        Text(stringResource(R.string.chapter_children_safe_word_save))
                    }
                    if (state.childSafeWord.isNotEmpty() || safeWordDraft.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                safeWordDraft = ""
                                onSaveSafeWord("")
                                safeWordSaved = false
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("childSafeWordClearButton"),
                        ) {
                            Text(stringResource(R.string.chapter_children_safe_word_clear))
                        }
                    }
                }
                if (safeWordSaved) {
                    Text(
                        text = stringResource(R.string.chapter_children_safe_word_saved),
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsGreen,
                    )
                }
            }
        }

        item(key = "children_talking_tips") {
            ChapterInfoCard(
                titleRes = R.string.chapter_children_tips_title,
                bodyRes = R.string.chapter_children_tips_body,
                actions = listOf(
                    ChapterActionLink(
                        labelRes = R.string.chapter_legal_fvil_call,
                        phone = "310-1818",
                    ),
                ),
            )
        }

        item(key = "pets_support") {
            ChapterInfoCard(
                titleRes = R.string.chapter_pets_support_title,
                bodyRes = R.string.chapter_pets_support_body,
                actions = listOf(
                    ChapterActionLink(
                        labelRes = R.string.chapter_pets_acws_call,
                        phone = "1-866-331-3933",
                    ),
                ),
            )
        }

        item(key = "pets_checklist") {
            ChapterChecklistCard(
                titleRes = R.string.chapter_pets_checklist_title,
                subtitleRes = R.string.chapter_pets_checklist_subtitle,
                items = petsChecklistItems,
                checkedIds = state.checkedIds,
                onToggle = onToggleChecklist,
            )
        }
    }
}
