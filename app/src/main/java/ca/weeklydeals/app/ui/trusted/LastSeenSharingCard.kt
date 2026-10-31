package ca.weeklydeals.app.ui.trusted

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsDanger
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText

/** Last-seen sharing switch for the survivor's Trusted contacts screen (#10). Off by default. */
@Composable
fun LastSeenSharingCard(
    state: LastSeenSharingUiState,
    onToggle: (enabled: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val toggleLabel = stringResource(R.string.trusted_last_seen_toggle)
    Surface(
        modifier = modifier.fillMaxWidth().testTag("lastSeenSharingCard"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    toggleLabel,
                    modifier = Modifier.weight(1f),
                    color = DealsText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = state.enabled,
                    onCheckedChange = onToggle,
                    enabled = !state.loading && !state.saving,
                    modifier = Modifier.testTag("lastSeenSharingToggle").semantics {
                        contentDescription = toggleLabel
                    },
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.trusted_last_seen_description),
                color = DealsMuted,
                fontSize = 11.sp,
            )
            state.error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it.asString(), modifier = Modifier.testTag("lastSeenSharingError"), color = DealsDanger, fontSize = 12.sp)
            }
        }
    }
}

@Preview(name = "Last-seen sharing - off", showBackground = true, widthDp = 393)
@Composable
private fun LastSeenSharingOffPreview() {
    WeeklyDealsTheme {
        LastSeenSharingCard(state = LastSeenSharingUiState(loading = false), onToggle = {}, modifier = Modifier.padding(20.dp))
    }
}

@Preview(name = "Last-seen sharing - error", showBackground = true, widthDp = 393)
@Composable
private fun LastSeenSharingErrorPreview() {
    WeeklyDealsTheme {
        LastSeenSharingCard(
            state = LastSeenSharingUiState(
                loading = false,
                error = UiText.Resource(R.string.trusted_last_seen_save_error),
            ),
            onToggle = {},
            modifier = Modifier.padding(20.dp),
        )
    }
}
