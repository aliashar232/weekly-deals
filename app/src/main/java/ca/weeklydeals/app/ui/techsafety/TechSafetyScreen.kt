package ca.weeklydeals.app.ui.techsafety

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsOnWarning
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.DealsWarning
import ca.weeklydeals.app.ui.theme.DealsWarningBorder

@Composable
fun TechSafetyRoute(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember(context) { TechSafetyStore(context) }
    var checkedIds by remember(store) { mutableStateOf(store.loadChecked()) }
    var detectedApps by remember(context) { mutableStateOf(MonitoringAppDetector.scan(context)) }
    var settingsError by remember { mutableStateOf(false) }

    TechSafetyScreen(
        steps = TechSafetyChecklist.steps,
        checkedIds = checkedIds,
        detectedApps = detectedApps,
        settingsUnavailable = settingsError,
        onToggleStep = { id ->
            val updated = TechSafetyChecklist.toggleStep(checkedIds, id)
            checkedIds = updated
            store.saveChecked(updated)
        },
        onResetChecklist = {
            checkedIds = emptySet()
            store.clear()
        },
        onRescan = {
            detectedApps = MonitoringAppDetector.scan(context)
        },
        onOpenSettings = { target ->
            settingsError = !TechSafetySettingsIntents.open(context, target)
        },
        modifier = modifier,
    )
}

@Composable
fun TechSafetyScreen(
    steps: List<TechSafetyStep>,
    checkedIds: Set<String>,
    detectedApps: List<DetectedMonitoringApp>,
    settingsUnavailable: Boolean,
    onToggleStep: (String) -> Unit,
    onResetChecklist: () -> Unit,
    onRescan: () -> Unit,
    onOpenSettings: (TechSafetySettingsTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("techSafetyList"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "warning") {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("techSafetyWarning"),
                shape = RoundedCornerShape(14.dp),
                color = DealsWarning,
                border = BorderStroke(1.dp, DealsWarningBorder),
            ) {
                Text(
                    text = stringResource(R.string.tech_safety_warning),
                    modifier = Modifier.padding(14.dp),
                    color = DealsOnWarning,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        item(key = "detectedApps") {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("techSafetyDetectedCard"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, DealsBorder),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.tech_safety_scan_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = DealsGreen,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onRescan,
                            modifier = Modifier.testTag("techSafetyRescan"),
                        ) {
                            Text(stringResource(R.string.tech_safety_rescan))
                        }
                    }
                    Text(
                        text = stringResource(R.string.tech_safety_scan_intro),
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsMuted,
                    )
                    if (detectedApps.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = DealsSoftGreen,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.tech_safety_scan_none),
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = DealsGreen,
                            )
                        }
                    } else {
                        detectedApps.forEach { app ->
                            DetectedAppRow(app)
                        }
                    }
                }
            }
        }

        item(key = "progress") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.tech_safety_progress, checkedIds.size, steps.size),
                    style = MaterialTheme.typography.titleSmall,
                    color = DealsText,
                    modifier = Modifier.weight(1f).testTag("techSafetyProgress"),
                )
                if (checkedIds.isNotEmpty()) {
                    TextButton(onClick = onResetChecklist, modifier = Modifier.testTag("techSafetyReset")) {
                        Text(stringResource(R.string.tech_safety_reset))
                    }
                }
            }
            if (settingsUnavailable) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.tech_safety_settings_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        items(steps, key = { it.id }) { step ->
            val checked = step.id in checkedIds
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("techSafetyStep_${step.id}"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, DealsBorder),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = checked,
                                role = Role.Checkbox,
                                onValueChange = { onToggleStep(step.id) },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Text(
                            text = stringResource(step.titleRes),
                            style = MaterialTheme.typography.titleSmall,
                            color = DealsText,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    Text(
                        text = stringResource(step.whyRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DealsText,
                    )
                    Text(
                        text = stringResource(step.howToCheckRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsMuted,
                    )
                    OutlinedButton(
                        onClick = { onOpenSettings(step.settingsTarget) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("techSafetySettings_${step.id}"),
                    ) {
                        Text(stringResource(step.settingsButtonRes))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetectedAppRow(app: DetectedMonitoringApp) {
    val rightsLabel = buildList {
        if (MonitoringRight.ACCESSIBILITY in app.rights) add(stringResource(R.string.tech_safety_right_accessibility))
        if (MonitoringRight.DEVICE_ADMIN in app.rights) add(stringResource(R.string.tech_safety_right_device_admin))
    }.joinToString(" · ")
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = DealsWarning,
        border = BorderStroke(1.dp, DealsWarningBorder),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = app.displayLabel,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = DealsOnWarning,
            )
            Text(
                text = rightsLabel,
                style = MaterialTheme.typography.bodySmall,
                color = DealsOnWarning,
            )
        }
    }
}
