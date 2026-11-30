package ca.weeklydeals.app.ui.supportcards

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.chapter.launchExternalLink
import ca.weeklydeals.app.ui.resources.ExternalLinkKind
import ca.weeklydeals.app.ui.resources.ExternalLinkNoticeDialog
import ca.weeklydeals.app.ui.resources.ExternalLinkNoticeGate
import ca.weeklydeals.app.ui.resources.LocalPrivateBrowser
import ca.weeklydeals.app.ui.resources.PendingExternalLink
import ca.weeklydeals.app.ui.resources.ResourceLinks
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsOnWarning
import ca.weeklydeals.app.ui.theme.DealsPanel
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.DealsWarning
import ca.weeklydeals.app.ui.theme.DealsWarningBorder

/** A group of providers under an optional heading, e.g. "Harm reduction (no need to stop using)". */
data class ResourceSection(val heading: String?, val resources: List<SupportResource>)

/** A checklist line; ticks are stored encrypted with the Next Chapter state. */
data class ChecklistEntry(val id: String, val label: String)

/**
 * The reusable card behind Pets (#130) and Substance support (#131): title, intro, notes,
 * provider rows and an optional checklist. Everything renders from local data, so it works with
 * no connection. Websites open only in the private in-app browser; calls go through the
 * one-time call-log notice. Nothing opens Chrome.
 */
@Composable
fun ResourceChecklistCard(
    /** Null when the screen already shows the title in its own header (the dashboard does). */
    title: String?,
    intro: String,
    sections: List<ResourceSection>,
    modifier: Modifier = Modifier,
    notes: List<String> = emptyList(),
    checklistTitle: String? = null,
    checklist: List<ChecklistEntry> = emptyList(),
    checkedIds: Set<String> = emptySet(),
    onToggle: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val privateBrowser = LocalPrivateBrowser.current
    val linkGate = remember(context) { ExternalLinkNoticeGate.forContext(context) }
    var pendingLink by remember { mutableStateOf<PendingExternalLink?>(null) }
    pendingLink?.let { pending ->
        ExternalLinkNoticeDialog(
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
    fun call(resource: SupportResource) {
        val intent = ResourceLinks.dial(resource.dialNumber) ?: return
        pendingLink = linkGate.request(ExternalLinkKind.CALL, intent, resource.phoneText ?: resource.dialNumber.orEmpty()) {
            launchExternalLink(context, it)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("resourceChecklistCard"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "title") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                title?.let { Text(it, style = MaterialTheme.typography.titleLarge, color = DealsGreen, fontWeight = FontWeight.SemiBold) }
                Text(intro, style = MaterialTheme.typography.bodyMedium, color = DealsText)
            }
        }
        items(notes, key = { "note_$it" }) { note -> NoteCard(note) }
        sections.forEachIndexed { index, section ->
            section.heading?.let { heading ->
                item(key = "heading_$index") {
                    Text(
                        heading,
                        style = MaterialTheme.typography.titleMedium,
                        color = DealsText,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 8.dp).testTag("resourceSection_$index"),
                    )
                }
            }
            items(section.resources, key = { "resource_${index}_${it.name}" }) { resource ->
                ResourceRow(
                    resource = resource,
                    onCall = { call(resource) },
                    onWebsite = privateBrowser?.let { browser -> resource.url?.let { url -> { browser(url) } } },
                )
            }
        }
        if (checklist.isNotEmpty()) {
            item(key = "checklist") {
                ChecklistCard(checklistTitle, checklist, checkedIds, onToggle)
            }
        }
        item(key = "offline") {
            Text(stringResource(R.string.support_offline_note), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        }
    }
}

@Composable
private fun NoteCard(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = DealsWarning,
        border = BorderStroke(1.dp, DealsWarningBorder),
    ) {
        Text(text, modifier = Modifier.padding(12.dp), color = DealsOnWarning, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ResourceRow(resource: SupportResource, onCall: () -> Unit, onWebsite: (() -> Unit)?) {
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("supportResource_${resource.name}"),
        shape = RoundedCornerShape(14.dp),
        color = DealsPanel,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(resource.name, style = MaterialTheme.typography.titleSmall, color = DealsText, fontWeight = FontWeight.SemiBold)
            if (!resource.verified) {
                Surface(shape = RoundedCornerShape(50), color = DealsWarning) {
                    Text(
                        stringResource(R.string.support_call_to_confirm),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = DealsOnWarning,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            if (resource.what.isNotEmpty()) Text(resource.what, style = MaterialTheme.typography.bodyMedium, color = DealsText)
            if (resource.area.isNotEmpty()) {
                Text(stringResource(R.string.support_area, resource.area), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
            }
            if (resource.note.isNotEmpty()) Text(resource.note, style = MaterialTheme.typography.bodySmall, color = DealsMuted)
            if (resource.dialNumber != null) {
                OutlinedButton(
                    onClick = onCall,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("supportCall_${resource.name}"),
                ) { Text(stringResource(R.string.support_call, resource.phoneText ?: resource.dialNumber)) }
            }
            if (onWebsite != null) {
                OutlinedButton(
                    onClick = onWebsite,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("supportWebsite_${resource.name}"),
                ) { Text(stringResource(R.string.support_website)) }
            }
        }
    }
}

@Composable
private fun ChecklistCard(
    title: String?,
    items: List<ChecklistEntry>,
    checkedIds: Set<String>,
    onToggle: ((String) -> Unit)?,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    color = DealsGreen,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.chapter_checklist_progress, items.count { it.id in checkedIds }, items.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = DealsMuted,
                )
            }
            items.forEach { item ->
                val checked = item.id in checkedIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(enabled = onToggle != null, role = Role.Checkbox) { onToggle?.invoke(item.id) }
                        .testTag("supportCheck_${item.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = DealsGreen))
                    Text(
                        item.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (checked) DealsMuted else DealsText,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
            }
        }
    }
}
