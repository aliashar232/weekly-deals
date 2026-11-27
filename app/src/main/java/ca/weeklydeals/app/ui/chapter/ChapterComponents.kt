package ca.weeklydeals.app.ui.chapter

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.resources.ResourceLinks
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsPanel
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText

data class ChapterChecklistItem(
    val id: String,
    @StringRes val labelRes: Int,
)

data class ChapterActionLink(
    @StringRes val labelRes: Int,
    val phone: String? = null,
    val url: String? = null,
)

internal fun launchExternalLink(context: Context, intent: Intent?) {
    if (intent == null) return
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No handler installed on this device.
    }
}

@Composable
internal fun ChapterModuleScaffold(
    @StringRes titleRes: Int,
    @StringRes introRes: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxSize()) {
        TextButton(
            onClick = onBack,
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .heightIn(min = 48.dp)
                .testTag("chapterBackToHub"),
        ) {
            Text(stringResource(R.string.chapter_back_hub))
        }
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "header") {
                Surface(
                    color = DealsSoftGreen,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(titleRes),
                            style = MaterialTheme.typography.titleLarge,
                            color = DealsGreen,
                        )
                        Text(
                            text = stringResource(introRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DealsText,
                        )
                        ca.weeklydeals.app.ui.components.ReadAloudButton(
                            stringResource(titleRes) + ". " + stringResource(introRes),
                        )
                    }
                }
            }
            content()
            item(key = "disclaimer") {
                Spacer(Modifier.height(4.dp))
                Surface(
                    color = DealsPanel,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DealsBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.chapter_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsMuted,
                        modifier = Modifier
                            .padding(14.dp)
                            .testTag("chapterDisclaimer"),
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
internal fun ChapterCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = if (highlighted) DealsSoftGreen else DealsPanel,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, if (highlighted) DealsGreen.copy(alpha = 0.35f) else DealsBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
internal fun ChapterInfoCard(
    @StringRes titleRes: Int,
    @StringRes bodyRes: Int,
    actions: List<ChapterActionLink> = emptyList(),
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // Same privacy path as Resources (#95, #113): websites open in the private in-app browser,
    // calls go through the one-time call-log notice. Nothing opens Chrome directly.
    val privateBrowser = ca.weeklydeals.app.ui.resources.LocalPrivateBrowser.current
    val linkGate = androidx.compose.runtime.remember(context) { ca.weeklydeals.app.ui.resources.ExternalLinkNoticeGate.forContext(context) }
    var pendingLink by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<ca.weeklydeals.app.ui.resources.PendingExternalLink?>(null) }
    fun openWebsite(url: String) {
        val safe = url.trim().takeIf { it.startsWith("https://") } ?: return
        val browser = privateBrowser
        if (browser != null) browser(safe) else launchExternalLink(context, ResourceLinks.website(safe))
    }
    pendingLink?.let { pending ->
        ca.weeklydeals.app.ui.resources.ExternalLinkNoticeDialog(
            pending = pending,
            onCopy = {
                ResourceLinks.copyToClipboard(context, pending.copyableValue)
                pendingLink = null
            },
            onContinue = {
                pendingLink = null
                linkGate.confirmAndOpen(pending) { launchExternalLink(context, it) }
            },
            onDismiss = { pendingLink = null },
        )
    }
    ChapterCard(modifier = modifier, highlighted = highlighted) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = DealsGreen,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(bodyRes),
            style = MaterialTheme.typography.bodyMedium,
            color = DealsText,
        )
        if (actions.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.forEach { action ->
                    OutlinedButton(
                        onClick = {
                            val phone = action.phone
                            val dial = phone?.let(ResourceLinks::dial)
                            when {
                                dial != null -> pendingLink = linkGate.request(
                                    ca.weeklydeals.app.ui.resources.ExternalLinkKind.CALL, dial, phone,
                                ) { launchExternalLink(context, it) }
                                action.url != null -> openWebsite(action.url)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(action.labelRes))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChapterChecklistCard(
    @StringRes titleRes: Int,
    @StringRes subtitleRes: Int? = null,
    items: List<ChapterChecklistItem>,
    checkedIds: Set<String>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val doneCount = items.count { it.id in checkedIds }
    ChapterCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                color = DealsGreen,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.chapter_checklist_progress, doneCount, items.size),
                style = MaterialTheme.typography.labelMedium,
                color = DealsMuted,
            )
        }
        if (subtitleRes != null) {
            Text(
                text = stringResource(subtitleRes),
                style = MaterialTheme.typography.bodySmall,
                color = DealsMuted,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items.forEach { item ->
                val checked = item.id in checkedIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Checkbox) { onToggle(item.id) }
                        .padding(vertical = 4.dp)
                        .testTag("chapterCheck_${item.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(checkedColor = DealsGreen),
                    )
                    Text(
                        text = stringResource(item.labelRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (checked) DealsMuted else DealsText,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
            }
        }
    }
}
