package ca.weeklydeals.app.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsDanger
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.text.DateFormat
import java.util.Date

/** One in-app notification with its real wording, shown only inside the unlocked app (#7). */
data class UpdateUiModel(
    val id: String,
    val title: UiText,
    val createdAt: Long,
    val read: Boolean,
    /** The conversation to open when tapped, or null if the update has nowhere to go. */
    val conversationId: String?,
)

data class UpdatesUiState(
    val items: List<UpdateUiModel> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: UiText? = null,
) {
    val unreadCount: Int get() = items.count { !it.read }
}

@Composable
fun UpdatesScreen(
    state: UpdatesUiState,
    onOpenUpdate: (UpdateUiModel) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        state.errorMessage?.let { message ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    message.asString(),
                    modifier = Modifier.weight(1f).testTag("updatesError"),
                    color = DealsDanger,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.hjc_retry))
                }
            }
        }

        when {
            state.isLoading -> Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = DealsGreen)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.hjc_updates_checking), color = DealsMuted)
            }

            state.items.isEmpty() -> Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(28.dp).testTag("updatesEmptyState"),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.hjc_updates_empty),
                    color = DealsGreen,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.hjc_updates_empty_description),
                    color = DealsMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }

            else -> LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("updatesList"),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(state.items, key = UpdateUiModel::id) { update ->
                    UpdateRow(update, onClick = { onOpenUpdate(update) })
                    HorizontalDivider(color = DealsBorder)
                }
            }
        }
    }
}

@Composable
private fun UpdateRow(update: UpdateUiModel, onClick: () -> Unit) {
    val title = update.title.asString()
    val unreadDescription = stringResource(R.string.hjc_unread_update, title)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { if (!update.read) contentDescription = unreadDescription }
            .testTag("update_${update.id}")
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(10.dp)
                .background(if (update.read) Color.Transparent else DealsGreen, CircleShape),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = DealsText,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (update.read) FontWeight.Normal else FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(update.createdAt)),
                color = DealsMuted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun UpdatesPreview() {
    WeeklyDealsTheme {
        UpdatesScreen(
            state = UpdatesUiState(
                items = listOf(
                    UpdateUiModel("u-1", UiText.Resource(R.string.hjc_update_message_named, listOf("Alex Sample")), 1_760_000_000_000, read = false, "c-1"),
                    UpdateUiModel("u-2", UiText.Resource(R.string.hjc_update_message_named, listOf("Jordan Example")), 1_759_990_000_000, read = true, "c-2"),
                ),
            ),
            onOpenUpdate = {},
            onRetry = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun UpdatesEmptyPreview() {
    WeeklyDealsTheme { UpdatesScreen(UpdatesUiState(), onOpenUpdate = {}, onRetry = {}) }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun UpdatesErrorPreview() {
    WeeklyDealsTheme {
        UpdatesScreen(UpdatesUiState(errorMessage = UiText.Resource(R.string.hjc_updates_load_error)), onOpenUpdate = {}, onRetry = {})
    }
}
