package ca.weeklydeals.app.ui.chapter

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.chapter.ChapterState
import ca.weeklydeals.app.data.chapter.CourtDateItem
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import java.time.LocalDate

internal val legalChecklistItems = listOf(
    ChapterChecklistItem("legal_order_copy", R.string.chapter_legal_check_order_copy),
    ChapterChecklistItem("legal_police_file", R.string.chapter_legal_check_police_file),
    ChapterChecklistItem("legal_case_numbers", R.string.chapter_legal_check_case_numbers),
    ChapterChecklistItem("legal_support_person", R.string.chapter_legal_check_support_person),
)

@Composable
internal fun LegalCourtScreen(
    state: ChapterState,
    upcomingCourtDates: List<CourtDateItem>,
    onToggleChecklist: (String) -> Unit,
    onAddCourtDate: (LocalDate, String) -> Boolean,
    onRemoveCourtDate: (String) -> Unit,
    onPrepareEvidence: (() -> Unit)?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var dateInput by remember { mutableStateOf("") }
    var labelInput by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<Int?>(null) }

    ChapterModuleScaffold(
        titleRes = R.string.chapter_legal_title,
        introRes = R.string.chapter_legal_intro,
        onBack = onBack,
        modifier = modifier,
    ) {
        item(key = "epo_info") {
            ChapterInfoCard(
                titleRes = R.string.chapter_legal_epo_title,
                bodyRes = R.string.chapter_legal_epo_body,
                actions = listOf(
                    ChapterActionLink(
                        labelRes = R.string.chapter_legal_epo_open,
                        url = "https://www.alberta.ca/get-emergency-protection-order",
                    ),
                ),
            )
        }

        item(key = "clares_law") {
            ChapterInfoCard(
                titleRes = R.string.chapter_legal_clare_title,
                bodyRes = R.string.chapter_legal_clare_body,
                actions = listOf(
                    ChapterActionLink(
                        labelRes = R.string.chapter_legal_clare_open,
                        url = "https://www.alberta.ca/clares-law",
                    ),
                ),
            )
        }

        item(key = "legal_aid_info_line") {
            ChapterInfoCard(
                titleRes = R.string.chapter_legal_aid_title,
                bodyRes = R.string.chapter_legal_aid_body,
                actions = listOf(
                    ChapterActionLink(
                        labelRes = R.string.chapter_legal_fvil_call,
                        phone = "310-1818",
                    ),
                    ChapterActionLink(
                        labelRes = R.string.chapter_legal_aid_call,
                        phone = "1-866-845-3425",
                    ),
                    ChapterActionLink(
                        labelRes = R.string.chapter_legal_aid_open,
                        url = "https://www.legalaid.ab.ca",
                    ),
                ),
            )
        }

        item(key = "court_dates") {
            ChapterCard {
                Text(
                    text = stringResource(R.string.chapter_legal_dates_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = DealsGreen,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.chapter_legal_dates_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsMuted,
                )
                OutlinedTextField(
                    value = dateInput,
                    onValueChange = { dateInput = it.take(16); formError = null },
                    label = { Text(stringResource(R.string.chapter_legal_date_input_label)) },
                    placeholder = { Text(stringResource(R.string.chapter_legal_date_input_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("courtDateInput"),
                )
                OutlinedTextField(
                    value = labelInput,
                    onValueChange = { labelInput = it.take(120); formError = null },
                    label = { Text(stringResource(R.string.chapter_legal_label_input_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("courtLabelInput"),
                )
                formError?.let { errorRes ->
                    Text(
                        text = stringResource(errorRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Button(
                    onClick = {
                        val parsed = parseCourtDate(dateInput)
                        val cleanLabel = labelInput.trim()
                        when {
                            parsed == null -> formError = R.string.chapter_legal_date_error
                            cleanLabel.isEmpty() -> formError = R.string.chapter_legal_label_error
                            else -> {
                                if (onAddCourtDate(parsed, cleanLabel)) {
                                    dateInput = ""
                                    labelInput = ""
                                    formError = null
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("courtDateAddButton"),
                ) {
                    Text(stringResource(R.string.chapter_legal_date_add))
                }

                if (upcomingCourtDates.isEmpty()) {
                    Text(
                        text = stringResource(R.string.chapter_legal_dates_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsMuted,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        upcomingCourtDates.forEach { item ->
                            Surface(
                                color = DealsSoftGreen.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, DealsBorder),
                                modifier = Modifier.fillMaxWidth().testTag("courtDateItem_${item.id}"),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.date,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = DealsGreen,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = item.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = DealsText,
                                        )
                                    }
                                    TextButton(
                                        onClick = { onRemoveCourtDate(item.id) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(stringResource(R.string.chapter_legal_date_remove))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (onPrepareEvidence != null) {
            item(key = "prepare_evidence") {
                ChapterCard(highlighted = true) {
                    Text(
                        text = stringResource(R.string.chapter_legal_evidence_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = DealsGreen,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.chapter_legal_evidence_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DealsText,
                    )
                    Button(
                        onClick = onPrepareEvidence,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("prepareEvidenceButton"),
                    ) {
                        Text(stringResource(R.string.chapter_legal_prepare_evidence))
                    }
                }
            }
        }

        item(key = "legal_checklist") {
            ChapterChecklistCard(
                titleRes = R.string.chapter_legal_checklist_title,
                items = legalChecklistItems,
                checkedIds = state.checkedIds,
                onToggle = onToggleChecklist,
            )
        }
    }
}

internal fun parseCourtDate(raw: String): LocalDate? =
    runCatching { LocalDate.parse(raw.trim()) }.getOrNull()
