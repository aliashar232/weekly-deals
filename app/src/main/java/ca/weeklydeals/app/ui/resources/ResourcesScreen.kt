package ca.weeklydeals.app.ui.resources

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.res.stringResource

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.local.entity.ResourceEntity
import ca.weeklydeals.app.ui.theme.*
import ca.weeklydeals.app.data.repository.Availability
import ca.weeklydeals.app.data.repository.ResourceHours
import java.time.Instant
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

@Composable
fun ResourcesScreen(
    state: ResourcesUiState,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    openIntent: ((Intent) -> Unit)? = null,
    onSaveCard: (suspend (String, String) -> Unit)? = null,
    onOpenWebsite: ((String) -> Unit)? = null,
) {
    var openOnly by remember { mutableStateOf(false) }
    var showSignal by remember { mutableStateOf(false) }
    var need by remember { mutableStateOf<Need?>(null) }
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Instant.now()
            delay(60_000L - now.toEpochMilli() % 60_000L)
        }
    }
    val displayed = state.directory.filter {
        (!openOnly || ResourceHours.status(it, now) == Availability.OPEN) &&
            (need == null || ResourceNeedFilter.matches(it, need!!))
    }
    val context = LocalContext.current
    val localPrivateBrowser = LocalPrivateBrowser.current
    var inlineBrowserUrl by remember { mutableStateOf<String?>(null) }
    val linkGate = remember(context) { ExternalLinkNoticeGate.forContext(context) }
    var pendingLink by remember { mutableStateOf<PendingExternalLink?>(null) }
    var linkError by remember { mutableStateOf<UiText?>(null) }
    var saving by remember { mutableStateOf<ResourceEntity?>(null) }
    var notice by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    if (showSignal) {
        SignalForHelpScreen(onClose = { showSignal = false }, modifier = modifier)
        return
    }
    inlineBrowserUrl?.let { url ->
        PrivateBrowserScreen(
            url = url,
            onClose = { inlineBrowserUrl = null },
            modifier = modifier,
        )
        return
    }
    saving?.let { resource ->
        var reminder by remember(resource.id) { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { if (!busy) saving = null }, title = { Text(resource.name) }, text = {
            Column {
                Text("Keep today’s contact details and hours in your private directory.")
                OutlinedTextField(reminder, { if (it.length <= 240) reminder = it }, label = { Text("Personal reminder (optional)") })
                if (failed) Text("Couldn’t save this card. Try again.")
            }
        }, confirmButton = { Button(enabled = !busy, onClick = {
            busy = true
            scope.launch {
                failed = !ca.weeklydeals.app.ui.entries.confirmed { requireNotNull(onSaveCard)(resource.id, reminder) }
                busy = false
                if (!failed) { saving = null; notice = "Card saved for offline use." }
            }
        }) { Text("Save offline card") } }, dismissButton = { TextButton(enabled = !busy, onClick = { saving = null }) { Text("Cancel") } })
    }
    fun open(intent: Intent) {
        linkError = null
        try {
            if (openIntent != null) openIntent(intent) else context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            linkError = UiText.Resource(R.string.hidden_no_app_is_available_to_open_this_b172)
        } catch (_: SecurityException) {
            linkError = UiText.Resource(R.string.hidden_this_device_could_not_open_this_link_1f45)
        }
    }
    fun requestExternalLink(kind: ExternalLinkKind, intent: Intent, copyableValue: String) {
        pendingLink = linkGate.request(kind, intent, copyableValue, ::open)
    }
    fun openResourceWebsite(url: String) {
        val safeUrl = ResourceLinks.privateWebsiteUrl(url) ?: return
        when {
            onOpenWebsite != null -> onOpenWebsite(safeUrl)
            localPrivateBrowser != null -> localPrivateBrowser(safeUrl)
            openIntent != null -> ResourceLinks.website(safeUrl)?.let { openIntent(it) }
            else -> inlineBrowserUrl = safeUrl
        }
    }
    val copiedMessage = stringResource(R.string.resources_link_copied)
    pendingLink?.let { pending ->
        ExternalLinkNoticeDialog(
            pending = pending,
            onCopy = {
                ResourceLinks.copyToClipboard(context, pending.copyableValue)
                notice = copiedMessage
                pendingLink = null
            },
            onContinue = {
                pendingLink = null
                linkGate.confirmAndOpen(pending, ::open)
            },
            onDismiss = { pendingLink = null },
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("resourcesList"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(R.string.hidden_edmonton_and_alberta_support_services_95b1), color = DealsText)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.hidden_saved_on_this_device_for_offline_browsing_b6fb),
                color = DealsMuted, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onRefresh, enabled = !state.isRefreshing,
                modifier = Modifier.testTag("refreshResources")) {
                Text(if (state.isRefreshing) stringResource(R.string.hidden_refreshing) else stringResource(R.string.hidden_refresh_directory_bbec))
            }
            state.refreshMessage?.let { Text(it.asString(), color = DealsMuted, modifier = Modifier.testTag("resourcesRefreshMessage")) }
            OutlinedButton(onClick = { showSignal = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("openSignalForHelp")) {
                Text(stringResource(R.string.signal_open))
            }
            if (notice.isNotEmpty()) Text(notice)
            linkError?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
        }
        if (state.isLoading) {
            item { CircularProgressIndicator(modifier = Modifier.testTag("resourcesLoading")) }
        } else if (state.loadError != null) {
            item {
                Text(state.loadError.asString(), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRetry, modifier = Modifier.testTag("resourcesRetry")) { Text(stringResource(R.string.hidden_try_again_042c)) }
            }
        } else {
            // ── Your saved services (USER rows) ──────────────────────────────────────────────
            item(key = "sectionHeader-personal") {
                Text(stringResource(R.string.resources_personal_header), color = DealsText, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("sectionHeaderPersonal"))
            }
            // Slot for Japesh's 25.1 add/edit/delete buttons — drop them here.
            item(key = "personalResources-slot") {
                // Placeholder column; 25.1 will replace this with the button row.
                Column(modifier = Modifier.testTag("personalResources")) {}
            }
            if (state.personal.isEmpty()) {
                item(key = "personalEmpty") {
                    Text(stringResource(R.string.resources_personal_empty),
                        color = DealsMuted, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("personalResourcesEmpty"))
                }
            } else {
                items(state.personal.sortedBy { it.name.lowercase() }, key = { "personal-" + it.id }) { resource ->
                    ResourceCard(resource, ::requestExternalLink, ::openResourceWebsite, label = stringResource(R.string.resources_added_by_you))
                }
            }
            // ── Default directory (DEFAULT rows) ─────────────────────────────────────────────
            item(key = "sectionHeader-directory") {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.resources_directory_header), color = DealsText, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = openOnly, onClick = { now = Instant.now(); openOnly = !openOnly },
                        label = { Text(stringResource(R.string.resources_open_now)) }, modifier = Modifier.testTag("resourcesOpenNow"))
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Need.entries.forEach { option ->
                        FilterChip(selected = need == option, onClick = { need = if (need == option) null else option },
                            label = { Text(stringResource(option.labelRes)) },
                            modifier = Modifier.testTag(if (option == Need.Campus) "resourcesCampusFilter" else "resourcesNeed-" + option.name))
                    }
                }
                if (openOnly) Text(stringResource(R.string.resources_open_now_notice), color = DealsMuted)
            }
            if (state.directory.isEmpty()) {
                item(key = "directoryEmpty") {
                    Text(stringResource(R.string.hidden_no_services_saved_yet_refresh_the_directory_5d59),
                        modifier = Modifier.testTag("directoryEmpty"))
                }
            } else {
                if (displayed.isEmpty()) item { Text(stringResource(R.string.resources_none_open)) }
                ResourceCategory.entries.forEach { category ->
                    val group = ResourceNeedFilter.sortOpenFirst(displayed.filter { it.category == category }, now)
                    if (group.isNotEmpty()) {
                        item(key = "category-" + category.name) {
                            Text(category.label(), color = DealsGreen, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.testTag("resourceCategory-" + category.name))
                        }
                        items(group, key = { it.id }) { resource ->
                            ResourceCard(resource, ::requestExternalLink, ::openResourceWebsite)
                            if (onSaveCard != null) TextButton(onClick = { saving = resource }) { Text("Save offline card") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResourceCategory.label(): String = when (this) {
    ResourceCategory.HOTLINE -> stringResource(R.string.hidden_hotlines_fb79)
    ResourceCategory.SHELTER -> stringResource(R.string.hidden_shelters_a5c3)
    ResourceCategory.LEGAL -> stringResource(R.string.hidden_legal_support_3e7b)
    ResourceCategory.COUNSELLING -> stringResource(R.string.hidden_counselling_9719)
    ResourceCategory.CRISIS -> stringResource(R.string.hidden_crisis_lines_2e5e)
    ResourceCategory.CAMPUS -> stringResource(R.string.resources_category_campus)
}

@Composable
private fun ResourceCard(
    resource: ResourceEntity,
    onRequestLink: (ExternalLinkKind, Intent, String) -> Unit,
    onOpenWebsite: (String) -> Unit,
    label: String? = null,
) {
    Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, DealsBorder),
        modifier = Modifier.fillMaxWidth().testTag("resource-" + resource.id)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(resource.name, fontWeight = FontWeight.SemiBold, color = DealsText)
            resource.savedAt?.let { Text("Saved " + java.text.DateFormat.getDateInstance().format(java.util.Date(it))) }
            resource.privateReminder?.takeIf { it.isNotBlank() }?.let { Text(it) }
            label?.let { Text(it, color = DealsMuted, style = MaterialTheme.typography.labelSmall) }
            if (resource.open24h) {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(stringResource(R.string.hidden_available_24_7_29e1),
                        Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.labelMedium)
                }
            } else {
                val hours = ResourceHours.display(resource.weeklyHours)
                if (hours.isEmpty()) Text(stringResource(R.string.resources_hours_unknown), color = DealsMuted)
                else hours.forEach { Text(it, color = DealsMuted) }
            }
            resource.address?.let { Text(it, color = DealsMuted) }
            resource.phone?.let { Text(it, color = DealsText) }
            resource.website?.let { Text(it, color = DealsMuted, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ResourceLinks.dial(resource.phone)?.let { intent ->
                    OutlinedButton(onClick = { onRequestLink(ExternalLinkKind.CALL, intent, resource.phone.orEmpty()) },
                        modifier = Modifier.testTag("callResource-" + resource.id)) { Text(stringResource(R.string.hidden_call_291a)) }
                }
                ResourceLinks.privateWebsiteUrl(resource.website)?.let { url ->
                    OutlinedButton(onClick = { onOpenWebsite(url) },
                        modifier = Modifier.testTag("websiteResource-" + resource.id)) { Text(stringResource(R.string.hidden_website_2e8a)) }
                }
            }
            if (ResourceLinks.dial(resource.phone) == null && ResourceLinks.privateWebsiteUrl(resource.website) == null) {
                Text(stringResource(R.string.hidden_contact_details_unavailable_f578), color = DealsMuted)
            }
        }
    }
}