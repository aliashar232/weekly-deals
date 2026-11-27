package ca.weeklydeals.app.ui.preparation

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.local.entity.SafetyPlanContactEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import ca.weeklydeals.app.ui.components.CodeImage
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText

enum class HandoffNeed(@StringRes val labelRes: Int) {
    SHELTER(R.string.handoff_need_shelter),
    PROTECTION_ORDER(R.string.handoff_need_protection_order),
    MONEY(R.string.handoff_need_money),
    HOUSING(R.string.handoff_need_housing),
    COUNSELLING(R.string.handoff_need_counselling),
    CHILDREN(R.string.handoff_need_children),
    PETS(R.string.handoff_need_pets),
}

data class HandoffCardData(
    val name: String = "",
    val safeContact: String = "",
    val safeTimes: String = "",
    val needs: Set<HandoffNeed> = emptySet(),
    val languages: String = "",
    val accessibility: String = "",
    val note: String = "",
) {
    val isEmpty: Boolean
        get() = name.isBlank() &&
            safeContact.isBlank() &&
            safeTimes.isBlank() &&
            needs.isEmpty() &&
            languages.isBlank() &&
            accessibility.isBlank() &&
            note.isBlank()
}

data class HandoffCardLine(val label: String, val value: String)

data class HandoffCardLabels(
    val header: String,
    val name: String,
    val safeContact: String,
    val safeTimesPrefix: String,
    val needs: String,
    val languages: String,
    val accessibility: String,
    val note: String,
    val needNames: Map<HandoffNeed, String>,
)

object HandoffCardFormatter {
    const val DEFAULT_MAX_QR_LENGTH = 500
    private const val MAX_CONTACT_PREFILL = 120
    private const val MAX_NOTE_PREFILL = 180

    fun prefillFromPlan(
        plan: SafetyPlanEntity,
        contacts: List<SafetyPlanContactEntity>,
    ): HandoffCardData {
        val contact = contacts.firstOrNull()?.let { person ->
            listOf(person.name.trim(), person.phone.trim())
                .filter(String::isNotBlank)
                .joinToString(": ")
        } ?: firstLine(plan.supportPeople, MAX_CONTACT_PREFILL)

        val inferredNeeds = linkedSetOf<HandoffNeed>()
        if ("money" in plan.checkedItems) inferredNeeds += HandoffNeed.MONEY
        val dependentsLower = plan.dependents.lowercase()
        if ("children" in plan.checkedItems || "child" in dependentsLower || "kid" in dependentsLower) {
            inferredNeeds += HandoffNeed.CHILDREN
        }
        if ("pet" in dependentsLower || "dog" in dependentsLower || "cat" in dependentsLower) {
            inferredNeeds += HandoffNeed.PETS
        }
        if ("shelter" in plan.safePlace.lowercase() || "shelter" in plan.services.lowercase()) {
            inferredNeeds += HandoffNeed.SHELTER
        }

        val note = firstLine(plan.notes, MAX_NOTE_PREFILL)
            .ifBlank { firstLine(plan.dependents, MAX_NOTE_PREFILL) }

        return HandoffCardData(
            safeContact = contact.take(MAX_CONTACT_PREFILL),
            needs = inferredNeeds,
            note = note,
        )
    }

    fun lines(data: HandoffCardData, labels: HandoffCardLabels): List<HandoffCardLine> {
        val contactTrimmed = data.safeContact.trim()
        val timesTrimmed = data.safeTimes.trim()
        val combinedContact = when {
            contactTrimmed.isNotEmpty() && timesTrimmed.isNotEmpty() ->
                "$contactTrimmed (${labels.safeTimesPrefix}: $timesTrimmed)"
            contactTrimmed.isNotEmpty() -> contactTrimmed
            timesTrimmed.isNotEmpty() -> "${labels.safeTimesPrefix}: $timesTrimmed"
            else -> ""
        }
        val needsText = HandoffNeed.entries
            .filter { it in data.needs }
            .mapNotNull { labels.needNames[it] }
            .joinToString(", ")

        return listOf(
            HandoffCardLine(labels.name, data.name.trim()),
            HandoffCardLine(labels.safeContact, combinedContact),
            HandoffCardLine(labels.needs, needsText),
            HandoffCardLine(labels.languages, data.languages.trim()),
            HandoffCardLine(labels.accessibility, data.accessibility.trim()),
            HandoffCardLine(labels.note, data.note.trim()),
        ).filter { it.value.isNotEmpty() }
    }

    fun toQrPayload(
        data: HandoffCardData,
        labels: HandoffCardLabels,
        maxLength: Int = DEFAULT_MAX_QR_LENGTH,
    ): String {
        val cardLines = lines(data, labels)
        if (cardLines.isEmpty()) return ""
        val full = buildString {
            append(labels.header)
            cardLines.forEach { line ->
                append('\n')
                append(line.label)
                append(": ")
                append(line.value)
            }
        }
        if (full.length <= maxLength) return full
        val keep = (maxLength - 3).coerceAtLeast(1)
        return full.take(keep) + "..."
    }

    private fun firstLine(raw: String, maxChars: Int): String =
        raw.lineSequence()
            .map(String::trim)
            .firstOrNull(String::isNotEmpty)
            .orEmpty()
            .take(maxChars)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HandoffCardFullScreen(
    initial: HandoffCardData,
    onClose: () -> Unit,
) {
    var data by remember(initial) { mutableStateOf(initial) }
    var editing by remember { mutableStateOf(initial.isEmpty) }

    val needNames = HandoffNeed.entries.associateWith { stringResource(it.labelRes) }
    val labels = HandoffCardLabels(
        header = stringResource(R.string.handoff_qr_header),
        name = stringResource(R.string.handoff_field_name),
        safeContact = stringResource(R.string.handoff_field_contact),
        safeTimesPrefix = stringResource(R.string.handoff_field_safe_times),
        needs = stringResource(R.string.handoff_field_needs),
        languages = stringResource(R.string.handoff_field_languages),
        accessibility = stringResource(R.string.handoff_field_accessibility),
        note = stringResource(R.string.handoff_field_note),
        needNames = needNames,
    )
    val cardLines = remember(data, labels) { HandoffCardFormatter.lines(data, labels) }
    val qrPayload = remember(data, labels) { HandoffCardFormatter.toQrPayload(data, labels) }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().testTag("handoffFullScreen"),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.handoff_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = DealsGreen,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onClose,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("handoffClose"),
                    ) {
                        Text(stringResource(R.string.handoff_close))
                    }
                }

                Text(
                    text = stringResource(R.string.handoff_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsMuted,
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.5.dp, DealsGreen),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (cardLines.isEmpty()) {
                            Text(
                                text = stringResource(R.string.handoff_empty_card),
                                style = MaterialTheme.typography.bodyMedium,
                                color = DealsMuted,
                            )
                        } else {
                            cardLines.forEachIndexed { index, line ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = line.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = DealsMuted,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = line.value,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = DealsText,
                                    )
                                }
                                if (index < cardLines.lastIndex) {
                                    HorizontalDivider()
                                }
                            }
                        }

                        if (qrPayload.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            CodeImage(
                                code = qrPayload,
                                description = stringResource(R.string.handoff_qr_description),
                            )
                            Text(
                                text = stringResource(R.string.handoff_qr_caption),
                                style = MaterialTheme.typography.bodySmall,
                                color = DealsMuted,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { editing = !editing },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("handoffToggleEdit"),
                    ) {
                        Text(
                            stringResource(
                                if (editing) R.string.handoff_done_editing else R.string.handoff_edit_details,
                            ),
                        )
                    }
                    OutlinedButton(
                        onClick = { data = HandoffCardData() },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("handoffClear"),
                    ) {
                        Text(stringResource(R.string.handoff_clear_all))
                    }
                }

                if (editing) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = data.name,
                            onValueChange = { data = data.copy(name = it.take(80)) },
                            label = { Text(stringResource(R.string.handoff_field_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("handoffInputName"),
                        )
                        OutlinedTextField(
                            value = data.safeContact,
                            onValueChange = { data = data.copy(safeContact = it.take(120)) },
                            label = { Text(stringResource(R.string.handoff_field_contact)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("handoffInputContact"),
                        )
                        OutlinedTextField(
                            value = data.safeTimes,
                            onValueChange = { data = data.copy(safeTimes = it.take(100)) },
                            label = { Text(stringResource(R.string.handoff_field_safe_times)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("handoffInputTimes"),
                        )
                        Text(
                            text = stringResource(R.string.handoff_field_needs),
                            style = MaterialTheme.typography.titleSmall,
                            color = DealsText,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            HandoffNeed.entries.forEach { need ->
                                val selected = need in data.needs
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        val updated = if (selected) data.needs - need else data.needs + need
                                        data = data.copy(needs = updated)
                                    },
                                    label = { Text(stringResource(need.labelRes)) },
                                    modifier = Modifier.testTag("handoffNeed-${need.name}"),
                                )
                            }
                        }
                        OutlinedTextField(
                            value = data.languages,
                            onValueChange = { data = data.copy(languages = it.take(100)) },
                            label = { Text(stringResource(R.string.handoff_field_languages)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("handoffInputLanguages"),
                        )
                        OutlinedTextField(
                            value = data.accessibility,
                            onValueChange = { data = data.copy(accessibility = it.take(120)) },
                            label = { Text(stringResource(R.string.handoff_field_accessibility)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("handoffInputAccessibility"),
                        )
                        OutlinedTextField(
                            value = data.note,
                            onValueChange = { data = data.copy(note = it.take(180)) },
                            label = { Text(stringResource(R.string.handoff_field_note)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("handoffInputNote"),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.handoff_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsMuted,
                )
            }
        }
    }
}
