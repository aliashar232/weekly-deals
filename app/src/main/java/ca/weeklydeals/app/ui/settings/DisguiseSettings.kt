package ca.weeklydeals.app.ui.settings

import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.weather.CoverVariant

/** Picks which cover the locked app shows. The choice is applied on the next lock or Quick Exit. */
@Composable
fun DisguiseSettingsScreen(
    selected: CoverVariant,
    onSelect: (CoverVariant) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(16.dp)) {
        Text(stringResource(R.string.settings_disguise), style = MaterialTheme.typography.titleMedium)
        DisguiseOption(R.string.settings_disguise_deals, CoverVariant.DEALS, "disguiseDeals", selected, onSelect)
        DisguiseOption(R.string.settings_disguise_weather, CoverVariant.WEATHER, "disguiseWeather", selected, onSelect)
        // Story #103: dropping the disguise is a big step, so it always asks first.
        var confirmCompanion by remember { mutableStateOf(false) }
        DisguiseOption(R.string.settings_disguise_companion, CoverVariant.COMPANION, "disguiseCompanion", selected) {
            if (selected != CoverVariant.COMPANION) confirmCompanion = true
        }
        Text(
            stringResource(R.string.settings_disguise_companion_detail),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(start = 48.dp, end = 8.dp),
        )
        if (confirmCompanion) {
            AlertDialog(
                onDismissRequest = { confirmCompanion = false },
                title = { Text(stringResource(R.string.companion_confirm_title)) },
                text = { Text(stringResource(R.string.companion_confirm_body)) },
                confirmButton = {
                    TextButton(
                        onClick = { confirmCompanion = false; onSelect(CoverVariant.COMPANION) },
                        modifier = Modifier.testTag("companionConfirm"),
                    ) { Text(stringResource(R.string.companion_confirm_yes)) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmCompanion = false }) { Text(stringResource(R.string.companion_confirm_no)) }
                },
            )
        }
        Text(
            stringResource(R.string.settings_disguise_note),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun DisguiseOption(
    label: Int,
    variant: CoverVariant,
    tag: String,
    selected: CoverVariant,
    onSelect: (CoverVariant) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clickable(role = Role.RadioButton) { onSelect(variant) }.testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected == variant, onClick = null)
        Text(stringResource(label), Modifier.padding(start = 12.dp))
    }
}
