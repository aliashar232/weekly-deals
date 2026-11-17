package ca.weeklydeals.app.ui.settings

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
