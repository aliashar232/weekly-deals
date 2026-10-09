package ca.weeklydeals.app.ui.resources

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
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

@Composable
fun ResourcesScreen(
    state: ResourcesUiState,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    openIntent: ((Intent) -> Unit)? = null,
) {
    val context = LocalContext.current
    var linkError by remember { mutableStateOf<String?>(null) }
    fun open(intent: Intent) {
        linkError = null
        try {
            if (openIntent != null) openIntent(intent) else context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            linkError = "No app is available to open this link."
        } catch (_: SecurityException) {
            linkError = "This device could not open this link."
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("resourcesList"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Edmonton and Alberta support services", color = DealsText)
            Spacer(Modifier.height(8.dp))
            Text("Saved on this device for offline browsing. Calls and websites require service or a connection.",
                color = DealsMuted, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onRefresh, enabled = !state.isRefreshing,
                modifier = Modifier.testTag("refreshResources")) {
                Text(if (state.isRefreshing) "Refreshing..." else "Refresh directory")
            }
            state.refreshMessage?.let { Text(it, color = DealsMuted, modifier = Modifier.testTag("resourcesRefreshMessage")) }
            linkError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        if (state.isLoading) {
            item { CircularProgressIndicator(modifier = Modifier.testTag("resourcesLoading")) }
        } else if (state.loadError != null) {
            item {
                Text(state.loadError, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRetry, modifier = Modifier.testTag("resourcesRetry")) { Text("Try again") }
            }
        } else if (state.resources.isEmpty()) {
            item { Text("No services saved yet. Refresh the directory to try again.") }
        } else {
            ResourceCategory.entries.forEach { category ->
                val group = state.resources.filter { it.category == category }.sortedBy { it.name.lowercase() }
                if (group.isNotEmpty()) {
                    item(key = "category-" + category.name) {
                        Text(category.label(), color = DealsGreen, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("resourceCategory-" + category.name))
                    }
                    items(group, key = { it.id }) { resource ->
                        ResourceCard(resource, ::open)
                    }
                }
            }
        }
    }
}

private fun ResourceCategory.label(): String = when (this) {
    ResourceCategory.HOTLINE -> "Hotlines"
    ResourceCategory.SHELTER -> "Shelters"
    ResourceCategory.LEGAL -> "Legal support"
    ResourceCategory.COUNSELLING -> "Counselling"
    ResourceCategory.CRISIS -> "Crisis lines"
}

@Composable
private fun ResourceCard(resource: ResourceEntity, open: (Intent) -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, DealsBorder),
        modifier = Modifier.fillMaxWidth().testTag("resource-" + resource.id)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(resource.name, fontWeight = FontWeight.SemiBold, color = DealsText)
            if (resource.open24h) Text("Available 24/7", color = DealsMuted)
            resource.address?.let { Text(it, color = DealsMuted) }
            resource.phone?.let { Text(it, color = DealsText) }
            resource.website?.let { Text(it, color = DealsMuted, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ResourceLinks.dial(resource.phone)?.let { intent ->
                    OutlinedButton(onClick = { open(intent) },
                        modifier = Modifier.testTag("callResource-" + resource.id)) { Text("Call") }
                }
                ResourceLinks.website(resource.website)?.let { intent ->
                    OutlinedButton(onClick = { open(intent) },
                        modifier = Modifier.testTag("websiteResource-" + resource.id)) { Text("Website") }
                }
            }
            if (ResourceLinks.dial(resource.phone) == null && ResourceLinks.website(resource.website) == null) {
                Text("Contact details unavailable", color = DealsMuted)
            }
        }
    }
}