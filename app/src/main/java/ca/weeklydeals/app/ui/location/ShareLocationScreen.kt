package ca.weeklydeals.app.ui.location

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsDanger
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Wording shown before the system permission dialog. Must read like the cover deals app. */
val LOCATION_RATIONALE_TITLE = UiText.Resource(R.string.hidden_find_deals_near_you_96ef)
val LOCATION_RATIONALE_TEXT = UiText.Resource(R.string.hidden_weekly_deals_uses_your_location_to_find_2eee)

private val MinTouchTarget = 48.dp

/** Stateless stringResource(R.string.hidden_share_location_4c2b) screen; [ShareLocationRoute] supplies the state and callbacks. */
@Composable
fun ShareLocationScreen(
    state: ShareLocationUiState,
    onUpdateClick: () -> Unit,
    onRationaleAccept: () -> Unit,
    onRationaleDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onStopSharing: () -> Unit,
    onSendAlertClick: () -> Unit,
    onAlertConfirm: () -> Unit,
    onAlertDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    now: Long = System.currentTimeMillis(),
    onCancelAlertClick: (String) -> Unit = {},
    onCancelAlertConfirm: () -> Unit = {},
    onCancelAlertDismiss: () -> Unit = {},
    onSharingToggled: (Boolean) -> Unit = {},
    onViewerToggled: (String) -> Unit = {},
    onAdminsToggled: () -> Unit = {},
    onRetryViewers: () -> Unit = {},
    onCancelPreSendAlert: () -> Unit = {},
) {
    val updatingLabel = stringResource(R.string.hidden_updating_location_61d5)
    var countdownNow by remember { mutableLongStateOf(now) }
    LaunchedEffect(state.alertCountdownEndsAtMillis) {
        while (state.alertCountdownEndsAtMillis != null) {
            countdownNow = System.currentTimeMillis()
            delay(200)
        }
    }
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .testTag("shareLocationScreen"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.hidden_share_location_4c2b),
            style = MaterialTheme.typography.titleLarge,
            color = DealsText,
            modifier = Modifier.semantics { heading() },
        )
        LastKnownCard(state.lastKnown, state.permission, now)

        if (state.canControlSharing) {
            SharingControls(state, onSharingToggled, onViewerToggled, onAdminsToggled, onRetryViewers)
        }

        Button(
            onClick = onUpdateClick,
            enabled = !state.busy,
            colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MinTouchTarget)
                .testTag("updateLocationButton"),
        ) {
            if (state.busy) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .size(18.dp)
                        .semantics { contentDescription = updatingLabel },
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(stringResource(R.string.hidden_update_my_location_6b21))
        }

        if (state.permission == LocationPermissionStatus.PERMANENTLY_DENIED) {
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTarget)
                    .testTag("openSettingsButton"),
            ) {
                Text(stringResource(R.string.hidden_open_settings_fd71), color = DealsGreen)
            }
        }

        if (state.canShare) {
            OutlinedButton(
                onClick = onStopSharing,
                enabled = !state.busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTarget)
                    .testTag("stopSharingButton"),
            ) {
                Text(stringResource(R.string.hidden_stop_sharing_0e45), color = DealsGreen)
            }
        }

        state.message?.let { message ->
            Text(
                message.asString(),
                style = MaterialTheme.typography.bodyMedium,
                color = DealsText,
                modifier = Modifier
                    .testTag("shareLocationMessage")
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        if (state.canSendAlert) {
            HorizontalDivider(color = DealsBorder)
            Text(stringResource(R.string.hidden_emergency_3efe), style = MaterialTheme.typography.titleMedium, color = DealsText)
            Text(
                stringResource(R.string.hidden_alerts_your_trusted_contacts_with_your_last_32da),
                style = MaterialTheme.typography.bodyMedium,
                color = DealsMuted,
            )
            Button(
                onClick = onSendAlertClick,
                enabled = !state.alertSending && state.alertCountdownEndsAtMillis == null,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTarget)
                    .testTag("sendEmergencyAlertButton"),
            ) {
                Text(if (state.alertSending) stringResource(R.string.hidden_sending_alert_a187) else stringResource(R.string.hidden_send_emergency_alert_5ddb))
            }
            state.alertCountdownEndsAtMillis?.let { deadline ->
                val seconds = ((deadline - countdownNow).coerceAtLeast(0) + 999) / 1000
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("preSendAlertCountdown"),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, DealsBorder),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.alert_pre_send_countdown, seconds.toInt()), color = DealsText,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        OutlinedButton(
                            onClick = onCancelPreSendAlert,
                            modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget).testTag("cancelPreSendAlert"),
                        ) { Text(stringResource(R.string.alert_pre_send_cancel), color = DealsDanger) }
                    }
                }
            }
            OpenAlerts(state, onCancelAlertClick)
        }
    }

    if (state.cancelConfirmId != null) {
        AlertDialog(
            onDismissRequest = onCancelAlertDismiss,
            title = { Text(stringResource(R.string.hidden_cancel_alert_title)) },
            text = { Text(stringResource(R.string.hidden_cancel_alert_body)) },
            confirmButton = {
                TextButton(
                    onClick = onCancelAlertConfirm,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("confirmCancelAlert"),
                ) { Text(stringResource(R.string.hidden_cancel_alert_confirm), color = DealsDanger) }
            },
            dismissButton = {
                TextButton(
                    onClick = onCancelAlertDismiss,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("keepAlert"),
                ) { Text(stringResource(R.string.hidden_cancel_alert_keep), color = DealsMuted) }
            },
            modifier = Modifier.testTag("cancelAlertDialog"),
        )
    }

    if (state.showRationale) {
        AlertDialog(
            onDismissRequest = onRationaleDismiss,
            title = { Text(LOCATION_RATIONALE_TITLE.asString()) },
            text = { Text(LOCATION_RATIONALE_TEXT.asString()) },
            confirmButton = {
                TextButton(
                    onClick = onRationaleAccept,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("locationRationaleContinue"),
                ) { Text(stringResource(R.string.hidden_continue_2e02), color = DealsGreen) }
            },
            dismissButton = {
                TextButton(
                    onClick = onRationaleDismiss,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("locationRationaleDismiss"),
                ) { Text(stringResource(R.string.hidden_not_now_e457), color = DealsMuted) }
            },
            modifier = Modifier.testTag("locationRationaleDialog"),
        )
    }

    if (state.showAlertConfirm) {
        AlertDialog(
            onDismissRequest = onAlertDismiss,
            title = { Text(stringResource(R.string.hidden_send_emergency_alert_d857)) },
            text = { Text(stringResource(R.string.hidden_your_trusted_contacts_will_be_alerted_right_42a2)) },
            confirmButton = {
                TextButton(
                    onClick = onAlertConfirm,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("confirmEmergencyAlert"),
                ) { Text(stringResource(R.string.hidden_send_alert_fa13), color = DealsDanger) }
            },
            dismissButton = {
                TextButton(
                    onClick = onAlertDismiss,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("cancelEmergencyAlert"),
                ) { Text(stringResource(R.string.hidden_cancel_77df), color = DealsMuted) }
            },
            modifier = Modifier.testTag("emergencyAlertDialog"),
        )
    }
}

/** The survivor's open alerts, each with a way to cancel it as a false alarm (15.2). */
/** 57.1-57.3: the sharing switch and who can see the location. Nobody is ticked by default. */
@Composable
private fun SharingControls(
    state: ShareLocationUiState,
    onSharingToggled: (Boolean) -> Unit,
    onViewerToggled: (String) -> Unit,
    onAdminsToggled: () -> Unit,
    onRetryViewers: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag("locationSharingControls"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.location_sharing_title),
            style = MaterialTheme.typography.titleMedium,
            color = DealsText,
            modifier = Modifier.semantics { heading() },
        )
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = MinTouchTarget)
                .toggleable(value = state.sharingOn, role = Role.Switch, onValueChange = onSharingToggled)
                .testTag("locationSharingSwitch"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.location_sharing_switch), color = DealsText, modifier = Modifier.weight(1f))
            Switch(checked = state.sharingOn, onCheckedChange = null)
        }
        Text(
            stringResource(if (state.sharingOn) R.string.location_sharing_on_note else R.string.location_sharing_explainer),
            style = MaterialTheme.typography.bodySmall,
            color = DealsMuted,
        )
        AudienceRow(
            label = stringResource(R.string.location_sharing_support_staff),
            detail = stringResource(R.string.location_sharing_support_staff_detail),
            checked = state.audience.admins,
            onToggle = onAdminsToggled,
            tag = "audienceAdmins",
        )
        state.viewers.forEach { viewer ->
            AudienceRow(
                label = viewer.label,
                detail = null,
                checked = viewer.uid in state.audience.trustedUids,
                onToggle = { onViewerToggled(viewer.uid) },
                tag = "audienceViewer-${viewer.uid}",
            )
        }
        when {
            state.viewersLoading -> CircularProgressIndicator(color = DealsGreen, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            state.viewersFailed -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.location_sharing_contacts_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsMuted,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetryViewers, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(R.string.location_sharing_retry), color = DealsGreen)
                }
            }
            state.viewers.isEmpty() -> Text(
                stringResource(R.string.location_sharing_no_contacts),
                style = MaterialTheme.typography.bodySmall,
                color = DealsMuted,
                modifier = Modifier.testTag("audienceNoContacts"),
            )
        }
    }
}

@Composable
private fun AudienceRow(label: String, detail: String?, checked: Boolean, onToggle: () -> Unit, tag: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(Modifier.padding(start = 8.dp)) {
            Text(label, color = DealsText)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DealsMuted) }
        }
    }
}

@Composable
private fun OpenAlerts(state: ShareLocationUiState, onCancelAlertClick: (String) -> Unit) {
    state.openAlerts.forEach { alert ->
        Text(
            stringResource(
                R.string.hidden_open_alert_sent_at,
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(alert.createdAt)),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = DealsText,
            modifier = Modifier.testTag("openAlert-${alert.id}"),
        )
        OutlinedButton(
            onClick = { onCancelAlertClick(alert.id) },
            enabled = !state.cancelling,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MinTouchTarget)
                .testTag("cancelOpenAlert-${alert.id}"),
        ) {
            Text(
                if (state.cancelling) stringResource(R.string.hidden_cancelling_alert)
                else stringResource(R.string.hidden_cancel_alert_false_alarm),
                color = DealsText,
            )
        }
    }
}

@Composable
private fun LastKnownCard(reading: LocationReading?, permission: LocationPermissionStatus, now: Long) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = DealsSoftGreen,
        border = BorderStroke(1.dp, DealsBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lastKnownLocation"),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (reading == null) {
                Text(stringResource(R.string.hidden_no_location_saved_yet_aa55), style = MaterialTheme.typography.titleMedium, color = DealsText)
                Text(
                    stringResource(R.string.hidden_tap_update_my_location_to_save_where_faaa),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsMuted,
                )
            } else {
                Text(
                    formatUpdated(reading.recordedAt, now).asString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = DealsText,
                    modifier = Modifier.testTag("lastKnownTime"),
                )
                formatAccuracy(reading.accuracyMeters)?.let {
                    Text(it.asString(), style = MaterialTheme.typography.bodyMedium, color = DealsMuted)
                }
                Text(
                    formatCoordinates(reading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsMuted,
                    modifier = Modifier.testTag("lastKnownCoordinates"),
                )
            }
            if (permission == LocationPermissionStatus.APPROXIMATE) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.hidden_using_approximate_location_5381),
                        style = MaterialTheme.typography.labelMedium,
                        color = DealsMuted,
                        modifier = Modifier.testTag("approximateLocationNote"),
                    )
                }
            }
        }
    }
}

/** "Updated 3:42 PM" for today, otherwise "Updated Oct 3, 2026, 3:42 PM". */
fun formatUpdated(
    recordedAt: Long,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): UiText {
    val at = Instant.ofEpochMilli(recordedAt).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val formatter = if (at.toLocalDate() == today) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    } else {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    }
    return UiText.Resource(R.string.hidden_location_updated, listOf(formatter.withLocale(locale).format(at)))
}

/** "Accurate to about 12 m", or null when the provider gave no accuracy. */
fun formatAccuracy(accuracyMeters: Double): UiText? =
    if (accuracyMeters > 0.0 && accuracyMeters.isFinite()) UiText.Resource(R.string.hidden_location_accuracy, listOf(accuracyMeters.roundToInt())) else null

fun formatCoordinates(reading: LocationReading): String =
    String.format(Locale.US, "%.5f, %.5f", reading.latitude, reading.longitude)

@Preview(showBackground = true)
@Composable
private fun ShareLocationScreenPreview() {
    WeeklyDealsTheme {
        ShareLocationScreen(
            state = ShareLocationUiState(
                lastKnown = LocationReading(53.5461, -113.4938, 12.0, 0L),
                permission = LocationPermissionStatus.PRECISE,
                canShare = true,
                canSendAlert = true,
                message = ShareLocationViewModel.MSG_SHARED,
            ),
            onUpdateClick = {},
            onRationaleAccept = {},
            onRationaleDismiss = {},
            onOpenSettings = {},
            onStopSharing = {},
            onSendAlertClick = {},
            onAlertConfirm = {},
            onAlertDismiss = {},
            now = 0L,
        )
    }
}
