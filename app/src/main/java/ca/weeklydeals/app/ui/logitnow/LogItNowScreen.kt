package ca.weeklydeals.app.ui.logitnow

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.theme.DealsDanger
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date

/** Connects [LogItNowViewModel] to the screen. Ashar's #124 "Log what happened" button opens this. */
@Composable
fun LogItNowRoute(
    viewModel: LogItNowViewModel,
    onQuickExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val labels = rememberLogLabels()
    LogItNowScreen(
        state = state,
        onDraftChange = viewModel::updateDraft,
        onSave = { viewModel.save(labels) },
        onQuickExit = onQuickExit,
        modifier = modifier,
    )
}

@Composable
private fun rememberLogLabels(): LogLabels {
    val prompts = LogPrompt.entries.associateWith { stringResource(it.labelRes()) }
    val followed = stringResource(R.string.log_now_chip_followed)
    val breach = stringResource(R.string.log_now_chip_breach)
    val whenLabel = stringResource(R.string.log_now_when_label)
    val now = stringResource(R.string.log_now_when_now)
    val earlier = stringResource(R.string.log_now_when_earlier)
    val notSure = stringResource(R.string.log_now_when_not_sure)
    val guess = stringResource(R.string.log_now_guess)
    val where = stringResource(R.string.log_now_where)
    val who = stringResource(R.string.log_now_who)
    return remember(prompts, followed, breach, whenLabel, now, earlier, notSure, guess, where, who) {
        LogLabels(
            prompts = prompts,
            chipTitles = mapOf(LogChip.FOLLOWED to followed, LogChip.ORDER_BREACH to breach),
            whenLabel = whenLabel,
            now = now,
            earlier = earlier,
            notSure = notSure,
            guess = guess,
            where = where,
            who = who,
        )
    }
}

private fun LogPrompt.labelRes(): Int = when (this) {
    LogPrompt.FOLLOWED_THIS_TIME -> R.string.log_now_followed_this_time
    LogPrompt.FOLLOWED_BEFORE -> R.string.log_now_followed_before
    LogPrompt.FOLLOWED_PLACE -> R.string.log_now_followed_place
    LogPrompt.FOLLOWED_RECOGNISED -> R.string.log_now_followed_recognised
    LogPrompt.FOLLOWED_WITNESS -> R.string.log_now_followed_witness
    LogPrompt.BREACH_CONDITION -> R.string.log_now_breach_condition
    LogPrompt.BREACH_SAW -> R.string.log_now_breach_saw
    LogPrompt.BREACH_WITNESS -> R.string.log_now_breach_witness
    LogPrompt.BREACH_REPORTED -> R.string.log_now_breach_reported
    LogPrompt.BREACH_REFERENCE -> R.string.log_now_breach_reference
}

private fun LogChip.labelRes(): Int = when (this) {
    LogChip.FOLLOWED -> R.string.log_now_chip_followed
    LogChip.ORDER_BREACH -> R.string.log_now_chip_breach
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LogItNowScreen(
    state: LogItNowUiState,
    onDraftChange: ((LogItNowDraft) -> LogItNowDraft) -> Unit,
    onSave: () -> Unit,
    onQuickExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val draft = state.draft
    val enabled = !state.isSaving
    var showMore by rememberSaveable { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LogChip.entries.forEach { chip ->
                FilterChip(
                    selected = chip in draft.chips,
                    enabled = enabled,
                    onClick = { onDraftChange { it.copy(chips = if (chip in it.chips) it.chips - chip else it.chips + chip) } },
                    label = { Text(stringResource(chip.labelRes())) },
                    modifier = Modifier.testTag("logNowChip_${chip.name}"),
                )
            }
        }
        OutlinedTextField(
            value = draft.text,
            onValueChange = { value -> onDraftChange { it.copy(text = value) } },
            enabled = enabled,
            label = { Text(stringResource(R.string.log_now_what_happened)) },
            minLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            isError = state.showBlankError,
            supportingText = if (state.showBlankError) ({ Text(stringResource(R.string.log_now_blank)) }) else null,
            modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("logNowText"),
        )
        LogPrompt.entries.filter { it.chip in draft.chips }.forEach { prompt ->
            OutlinedTextField(
                value = draft.answers[prompt].orEmpty(),
                onValueChange = { value -> onDraftChange { it.copy(answers = it.answers + (prompt to value)) } },
                enabled = enabled,
                label = { Text(stringResource(prompt.labelRes())) },
                modifier = Modifier.fillMaxWidth().testTag("logNowPrompt_${prompt.name}"),
            )
        }
        TextButton(
            onClick = { showMore = !showMore },
            modifier = Modifier.testTag("logNowAddMore"),
        ) { Text(stringResource(if (showMore) R.string.log_now_hide_more else R.string.log_now_add_more)) }
        if (showMore) {
            Text(stringResource(R.string.log_now_when), fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WhenChoice.entries.forEach { choice ->
                    FilterChip(
                        selected = draft.whenChoice == choice,
                        enabled = enabled,
                        onClick = {
                            onDraftChange { it.copy(whenChoice = if (it.whenChoice == choice) null else choice) }
                            if (choice == WhenChoice.EARLIER && draft.whenChoice != choice) pickingTime = true
                        },
                        label = { Text(stringResource(choice.labelRes())) },
                        modifier = Modifier.testTag("logNowWhen_${choice.name}"),
                    )
                }
            }
            if (draft.whenChoice == WhenChoice.EARLIER) {
                OutlinedButton(onClick = { pickingTime = true }, enabled = enabled, modifier = Modifier.testTag("logNowPickTime")) {
                    Text(draft.earlierAt?.let(::formatLocal) ?: stringResource(R.string.log_now_pick_time))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !draft.isGuess,
                        enabled = enabled,
                        onClick = { onDraftChange { it.copy(isGuess = false) } },
                        label = { Text(stringResource(R.string.log_now_exact)) },
                    )
                    FilterChip(
                        selected = draft.isGuess,
                        enabled = enabled,
                        onClick = { onDraftChange { it.copy(isGuess = true) } },
                        label = { Text(stringResource(R.string.log_now_guess_chip)) },
                        modifier = Modifier.testTag("logNowGuess"),
                    )
                }
            }
            OutlinedTextField(
                value = draft.where,
                onValueChange = { value -> onDraftChange { it.copy(where = value) } },
                enabled = enabled,
                label = { Text(stringResource(R.string.log_now_where_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("logNowWhere"),
            )
            OutlinedTextField(
                value = draft.who,
                onValueChange = { value -> onDraftChange { it.copy(who = value) } },
                enabled = enabled,
                label = { Text(stringResource(R.string.log_now_who_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("logNowWho"),
            )
        }
        state.error?.let { Text(it.asString(), color = DealsDanger, modifier = Modifier.testTag("logNowError")) }
        state.savedAt?.let {
            Text(
                stringResource(R.string.log_now_saved, formatLocal(it)),
                color = DealsGreen,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("logNowSaved"),
            )
        }
        Button(
            onClick = onSave,
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("logNowSave"),
        ) {
            Text(
                stringResource(if (state.isSaving) R.string.log_now_saving else R.string.log_now_save),
                fontSize = 18.sp,
            )
        }
        OutlinedButton(
            onClick = onQuickExit,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("logNowLeave"),
        ) { Text(stringResource(R.string.log_now_leave), color = DealsDanger) }
        Text(stringResource(R.string.log_now_private_note), color = DealsMuted, fontSize = 12.sp)
    }

    if (pickingTime) {
        EarlierTimePicker(
            initial = draft.earlierAt,
            onDismiss = { pickingTime = false },
            onPicked = { millis -> onDraftChange { it.copy(earlierAt = millis) }; pickingTime = false },
        )
    }
}

private fun WhenChoice.labelRes(): Int = when (this) {
    WhenChoice.NOW -> R.string.log_now_when_now
    WhenChoice.EARLIER -> R.string.log_now_when_earlier
    WhenChoice.NOT_SURE -> R.string.log_now_when_not_sure
}

/** Date first, then time; nothing is stored until both are confirmed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EarlierTimePicker(initial: Long?, onDismiss: () -> Unit, onPicked: (Long) -> Unit) {
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(initial ?: System.currentTimeMillis()).atZone(zone)
    var date by remember { mutableStateOf<LocalDate?>(null) }
    val pickedDate = date
    if (pickedDate == null) {
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = start.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                TextButton(
                    onClick = {
                        picker.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    },
                    enabled = picker.selectedDateMillis != null,
                ) { Text(stringResource(R.string.log_now_ok)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.log_now_cancel)) } },
        ) { DatePicker(picker) }
    } else {
        val time = rememberTimePickerState(initialHour = start.hour, initialMinute = start.minute)
        AlertDialog(
            onDismissRequest = onDismiss,
            text = { TimePicker(time) },
            confirmButton = {
                TextButton(onClick = {
                    onPicked(pickedDate.atTime(LocalTime.of(time.hour, time.minute)).atZone(zone).toInstant().toEpochMilli())
                }) { Text(stringResource(R.string.log_now_ok)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.log_now_cancel)) } },
        )
    }
}

private fun formatLocal(time: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))

@Preview(name = "Log it now", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun LogItNowPreview() {
    WeeklyDealsTheme {
        LogItNowScreen(
            state = LogItNowUiState(draft = LogItNowDraft(text = "Sample entry for layout review.", chips = setOf(LogChip.FOLLOWED))),
            onDraftChange = {},
            onSave = {},
            onQuickExit = {},
        )
    }
}
