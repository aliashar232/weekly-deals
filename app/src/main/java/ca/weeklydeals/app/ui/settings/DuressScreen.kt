package ca.weeklydeals.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.crypto.DuressConfig
import ca.weeklydeals.app.data.crypto.DuressSettings
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText

/** Settings > Duress PIN (story 92); [settings] is `AppContainer.duressSettings`. */
@Composable
fun DuressRoute(settings: DuressSettings, modifier: Modifier = Modifier) {
    val viewModel: DuressViewModel = viewModel(key = "duress") { DuressViewModel(settings) }
    LaunchedEffect(Unit) { viewModel.refresh() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    DuressScreen(
        state = state,
        onSave = viewModel::save,
        onTurnOff = viewModel::turnOff,
        onSilentAlert = viewModel::setSilentAlert,
        onSaveDecoy = viewModel::saveDecoy,
        modifier = modifier,
    )
}

@Composable
fun DuressScreen(
    state: DuressState,
    onSave: (pin: String, confirmed: String) -> Unit,
    onTurnOff: () -> Unit,
    onSilentAlert: (Boolean) -> Unit,
    onSaveDecoy: (contactNames: List<String>, noteTitles: List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pin by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf("") }
    // Clear the PIN fields once a save or turn-off went through.
    LaunchedEffect(state.message) {
        if (state.message != null) {
            pin = ""
            confirmed = ""
        }
    }
    val defaultContacts = listOf(stringResource(R.string.duress_default_contact_1), stringResource(R.string.duress_default_contact_2))
    val defaultNotes = listOf(
        stringResource(R.string.duress_default_note_1),
        stringResource(R.string.duress_default_note_2),
        stringResource(R.string.duress_default_note_3),
    )
    // Saved names win; otherwise the survivor starts from editable defaults. Re-seeded when loaded.
    val savedContacts = state.config.contactNames
    val savedNotes = state.config.noteTitles
    var contacts by remember(savedContacts) { mutableStateOf(slots(savedContacts.ifEmpty { defaultContacts }, DuressConfig.MAX_CONTACTS)) }
    var notes by remember(savedNotes) { mutableStateOf(slots(savedNotes.ifEmpty { defaultNotes }, DuressConfig.MAX_NOTES)) }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.duress_intro), style = MaterialTheme.typography.bodyMedium, color = DealsText)
        Text(
            when (state.isSet) {
                true -> stringResource(R.string.duress_status_on)
                false -> stringResource(R.string.duress_status_off)
                null -> stringResource(R.string.duress_status_checking)
            },
            modifier = Modifier.testTag("duressStatus"),
            style = MaterialTheme.typography.titleSmall,
            color = DealsGreen,
        )
        PinField(
            if (state.isSet == true) stringResource(R.string.duress_pin_new) else stringResource(R.string.duress_pin),
            pin, { pin = it }, "duressPin",
        )
        PinField(stringResource(R.string.duress_pin_confirm), confirmed, { confirmed = it }, "duressPinConfirm", ImeAction.Done)
        state.error?.let {
            Text(it.asString(), Modifier.testTag("duressError"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        state.message?.let {
            Text(it.asString(), Modifier.testTag("duressMessage"), style = MaterialTheme.typography.bodyMedium, color = DealsGreen)
        }
        Button(
            onClick = { onSave(pin, confirmed) },
            enabled = !state.busy && state.isSet != null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("duressSave"),
        ) {
            if (state.busy) {
                CircularProgressIndicator(Modifier.height(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
            } else {
                Text(
                    if (state.isSet == true) stringResource(R.string.duress_change) else stringResource(R.string.duress_save),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (state.isSet == true) {
            OutlinedButton(
                onClick = onTurnOff,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("duressTurnOff"),
            ) {
                Text(stringResource(R.string.duress_turn_off), color = DealsGreen)
            }
        }

        HorizontalDivider(color = DealsBorder)
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(R.string.duress_silent_title), style = MaterialTheme.typography.bodyLarge, color = DealsText)
                Text(stringResource(R.string.duress_silent_detail), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
            }
            Switch(
                checked = state.silentAlert,
                onCheckedChange = onSilentAlert,
                enabled = !state.busy,
                modifier = Modifier.testTag("duressSilentAlert"),
            )
        }

        HorizontalDivider(color = DealsBorder)
        Text(stringResource(R.string.duress_decoy_heading), style = MaterialTheme.typography.titleMedium, color = DealsGreen)
        Text(stringResource(R.string.duress_decoy_intro), style = MaterialTheme.typography.bodyMedium, color = DealsText)
        contacts.forEachIndexed { index, value ->
            DecoyField(stringResource(R.string.duress_contact_label), value, "duressContact$index") { typed ->
                contacts = contacts.toMutableList().also { it[index] = typed }
            }
        }
        notes.forEachIndexed { index, value ->
            DecoyField(stringResource(R.string.duress_note_label), value, "duressNote$index") { typed ->
                notes = notes.toMutableList().also { it[index] = typed }
            }
        }
        OutlinedButton(
            onClick = { onSaveDecoy(contacts, notes) },
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("duressDecoySave"),
        ) {
            Text(stringResource(R.string.duress_decoy_save), color = DealsGreen)
        }
    }
}

@Composable
private fun DecoyField(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(DuressConfig.MAX_LENGTH)) },
        modifier = Modifier.fillMaxWidth().testTag(tag),
        label = { Text(label) },
        singleLine = true,
    )
}

/** [values] padded with empty boxes up to [count], so there is always room to add one. */
private fun slots(values: List<String>, count: Int): List<String> = (values + List(count) { "" }).take(count)
