package ca.weeklydeals.app.ui.codesign

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.codesign.CoDesignAnswer
import ca.weeklydeals.app.data.codesign.CoDesignSessionStore
import ca.weeklydeals.app.data.codesign.CoDesignStep
import ca.weeklydeals.app.data.codesign.CoDesignSummaryFormatter
import ca.weeklydeals.app.data.codesign.CoDesignTryTarget
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText

/** Settings > Review session (story #109). */
@Composable
fun CoDesignRoute(
    store: CoDesignSessionStore,
    canTry: (CoDesignTryTarget) -> Boolean,
    onTryFeature: (CoDesignTryTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: CoDesignViewModel = viewModel(key = "codesign") { CoDesignViewModel(store) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    CoDesignScreen(
        state = state,
        canTry = canTry,
        onTryFeature = onTryFeature,
        onSelectChoice = vm::selectChoice,
        onUpdateNote = vm::updateNote,
        onNext = vm::next,
        onSkip = vm::skip,
        onBack = vm::back,
        onJumpToStep = vm::jumpToStep,
        onOpenSummary = vm::openSummary,
        onShare = {
            val summary = CoDesignSummaryFormatter.format(state.answers, state.steps, context::getString)
            shareSessionNotes(context, summary)
        },
        onClear = vm::clearSession,
        modifier = modifier,
    )
}

@Composable
fun CoDesignScreen(
    state: CoDesignUiState,
    canTry: (CoDesignTryTarget) -> Boolean,
    onTryFeature: (CoDesignTryTarget) -> Unit,
    onSelectChoice: (stepId: String, choiceIndex: Int) -> Unit,
    onUpdateNote: (stepId: String, note: String) -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onBack: () -> Unit,
    onJumpToStep: (Int) -> Unit,
    onOpenSummary: () -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.showSummary) {
        CoDesignSummaryScreen(
            state = state,
            onBack = onBack,
            onEditStep = onJumpToStep,
            onShare = onShare,
            onClear = onClear,
            modifier = modifier,
        )
    } else {
        CoDesignStepScreen(
            state = state,
            canTry = canTry,
            onTryFeature = onTryFeature,
            onSelectChoice = onSelectChoice,
            onUpdateNote = onUpdateNote,
            onNext = onNext,
            onSkip = onSkip,
            onBack = onBack,
            onOpenSummary = onOpenSummary,
            modifier = modifier,
        )
    }
}

@Composable
private fun CoDesignStepScreen(
    state: CoDesignUiState,
    canTry: (CoDesignTryTarget) -> Boolean,
    onTryFeature: (CoDesignTryTarget) -> Unit,
    onSelectChoice: (stepId: String, choiceIndex: Int) -> Unit,
    onUpdateNote: (stepId: String, note: String) -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onBack: () -> Unit,
    onOpenSummary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val step = state.currentStep
    val answer = state.answers.answerFor(step.id)
    val totalSteps = state.steps.size
    val progress = (state.stepIndex + 1).toFloat() / totalSteps.coerceAtLeast(1).toFloat()

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.codesign_progress, state.stepIndex + 1, totalSteps),
                style = MaterialTheme.typography.labelLarge,
                color = DealsGreen,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("codesignProgress"),
            )
            if (state.answers.answeredCount(state.steps) > 0) {
                TextButton(
                    onClick = onOpenSummary,
                    modifier = Modifier.testTag("codesignJumpSummary"),
                ) {
                    Text(stringResource(R.string.codesign_view_summary))
                }
            }
        }

        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = DealsGreen,
            trackColor = DealsBorder,
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, DealsBorder),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = stringResource(step.titleRes),
                    style = MaterialTheme.typography.titleLarge,
                    color = DealsGreen,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("codesignStepTitle"),
                )
                Text(
                    text = stringResource(step.contextRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsText,
                )

                val tryTarget = step.tryDestination
                if (tryTarget != null && canTry(tryTarget)) {
                    OutlinedButton(
                        onClick = { onTryFeature(tryTarget) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("codesignTryIt"),
                    ) {
                        Text(stringResource(R.string.codesign_try_it), color = DealsGreen, fontWeight = FontWeight.SemiBold)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    step.choiceResList.forEachIndexed { index, choiceRes ->
                        ChoiceChipRow(
                            label = stringResource(choiceRes),
                            selected = answer.choiceIndex == index,
                            tag = "codesignChoice$index",
                            onClick = { onSelectChoice(step.id, index) },
                        )
                    }
                    ChoiceChipRow(
                        label = stringResource(R.string.codesign_choice_other),
                        selected = answer.choiceIndex == CoDesignAnswer.OTHER_CHOICE,
                        tag = "codesignChoiceOther",
                        onClick = { onSelectChoice(step.id, CoDesignAnswer.OTHER_CHOICE) },
                    )
                }

                OutlinedTextField(
                    value = answer.note,
                    onValueChange = { onUpdateNote(step.id, it.take(CoDesignAnswer.MAX_NOTE_LENGTH)) },
                    modifier = Modifier.fillMaxWidth().testTag("codesignNote"),
                    label = { Text(stringResource(step.notePromptRes)) },
                    minLines = 2,
                    maxLines = 5,
                )
            }
        }

        if (state.saveFailed) {
            Text(
                text = stringResource(R.string.codesign_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!state.isFirstStep) {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("codesignBack"),
                ) {
                    Text(stringResource(R.string.codesign_back), color = DealsGreen)
                }
            }
            TextButton(
                onClick = onSkip,
                modifier = Modifier.heightIn(min = 48.dp).testTag("codesignSkip"),
            ) {
                Text(stringResource(R.string.codesign_skip), color = DealsMuted)
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = onNext,
                modifier = Modifier.heightIn(min = 48.dp).testTag("codesignNext"),
            ) {
                Text(
                    text = if (state.isLastStep) {
                        stringResource(R.string.codesign_finish)
                    } else {
                        stringResource(R.string.codesign_next)
                    },
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun ChoiceChipRow(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderColor = if (selected) DealsGreen else DealsBorder
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) DealsGreen else DealsText,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun CoDesignSummaryScreen(
    state: CoDesignUiState,
    onBack: () -> Unit,
    onEditStep: (Int) -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmClear by remember { mutableStateOf(false) }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.codesign_clear_confirm_title)) },
            text = { Text(stringResource(R.string.codesign_clear_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClear()
                    },
                    modifier = Modifier.testTag("codesignClearConfirm"),
                ) {
                    Text(stringResource(R.string.codesign_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.codesign_cancel))
                }
            },
        )
    }

    val answeredSteps = state.steps.mapIndexedNotNull { index, step ->
        val answer = state.answers.answerFor(step.id)
        if (answer.isAnswered) Triple(index, step, answer) else null
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.codesign_summary_title),
            style = MaterialTheme.typography.titleLarge,
            color = DealsGreen,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag("codesignSummaryTitle"),
        )
        Text(
            text = stringResource(R.string.codesign_summary_subtitle, answeredSteps.size, state.steps.size),
            style = MaterialTheme.typography.bodyMedium,
            color = DealsMuted,
        )

        if (answeredSteps.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, DealsBorder),
            ) {
                Text(
                    text = stringResource(R.string.codesign_summary_empty),
                    modifier = Modifier.padding(18.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsText,
                )
            }
        } else {
            answeredSteps.forEach { (index, step, answer) ->
                SummaryStepCard(
                    stepNumber = index + 1,
                    step = step,
                    answer = answer,
                    onEdit = { onEditStep(index) },
                )
            }
        }

        HorizontalDivider(color = DealsBorder)

        Button(
            onClick = onShare,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("codesignShare"),
        ) {
            Text(stringResource(R.string.codesign_share), fontWeight = FontWeight.SemiBold)
        }

        OutlinedButton(
            onClick = { confirmClear = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("codesignClear"),
        ) {
            Text(stringResource(R.string.codesign_clear), color = DealsGreen)
        }

        TextButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("codesignBackToSteps"),
        ) {
            Text(stringResource(R.string.codesign_back_to_steps), color = DealsMuted)
        }
    }
}

@Composable
private fun SummaryStepCard(
    stepNumber: Int,
    step: CoDesignStep,
    answer: CoDesignAnswer,
    onEdit: () -> Unit,
) {
    Surface(
        onClick = onEdit,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "$stepNumber. ${stringResource(step.titleRes)}",
                style = MaterialTheme.typography.titleSmall,
                color = DealsGreen,
                fontWeight = FontWeight.SemiBold,
            )
            val choiceText = when (val choice = answer.choiceIndex) {
                null -> null
                CoDesignAnswer.OTHER_CHOICE -> stringResource(R.string.codesign_choice_other)
                in step.choiceResList.indices -> stringResource(step.choiceResList[choice])
                else -> null
            }
            if (choiceText != null) {
                Text(
                    text = "${stringResource(R.string.codesign_summary_choice_prefix)} $choiceText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsText,
                )
            }
            val note = answer.note.trim()
            if (note.isNotEmpty()) {
                Text(
                    text = "${stringResource(R.string.codesign_summary_note_prefix)} $note",
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsMuted,
                )
            }
        }
    }
}

private fun shareSessionNotes(context: Context, summaryText: String) {
    val title = context.getString(R.string.codesign_share_title)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, summaryText)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, title))
    }
}
