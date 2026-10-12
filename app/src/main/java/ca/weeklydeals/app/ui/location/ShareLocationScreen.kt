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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Wording shown before the system permission dialog. Must read like the cover deals app. */
const val LOCATION_RATIONALE_TITLE = "Find deals near you"
const val LOCATION_RATIONALE_TEXT = "Weekly Deals uses your location to find deals at stores near you."

private val EmergencyRed = Color(0xFFB3261E)
private val MinTouchTarget = 48.dp

/** Stateless "Share location" screen; [ShareLocationRoute] supplies the state and callbacks. */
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
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .testTag("shareLocationScreen"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "Share location",
            style = MaterialTheme.typography.titleLarge,
            color = DealsText,
            modifier = Modifier.semantics { heading() },
        )
        LastKnownCard(state.lastKnown, state.permission, now)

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
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .size(18.dp)
                        .semantics { contentDescription = "Updating location" },
                )
                Spacer(Modifier.width(8.dp))
            }
            Text("Update my location")
        }

        if (state.permission == LocationPermissionStatus.PERMANENTLY_DENIED) {
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTarget)
                    .testTag("openSettingsButton"),
            ) {
                Text("Open settings", color = DealsGreen)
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
                Text("Stop sharing", color = DealsGreen)
            }
        }

        state.message?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = DealsText,
                modifier = Modifier
                    .testTag("shareLocationMessage")
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        if (state.canSendAlert) {
            HorizontalDivider(color = DealsBorder)
            Text("Emergency", style = MaterialTheme.typography.titleMedium, color = DealsText)
            Text(
                "Alerts your trusted contacts with your last saved location.",
                style = MaterialTheme.typography.bodyMedium,
                color = DealsMuted,
            )
            Button(
                onClick = onSendAlertClick,
                enabled = !state.alertSending,
                colors = ButtonDefaults.buttonColors(containerColor = EmergencyRed, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTarget)
                    .testTag("sendEmergencyAlertButton"),
            ) {
                Text(if (state.alertSending) "Sending alert..." else "Send emergency alert")
            }
        }
    }

    if (state.showRationale) {
        AlertDialog(
            onDismissRequest = onRationaleDismiss,
            title = { Text(LOCATION_RATIONALE_TITLE) },
            text = { Text(LOCATION_RATIONALE_TEXT) },
            confirmButton = {
                TextButton(
                    onClick = onRationaleAccept,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("locationRationaleContinue"),
                ) { Text("Continue", color = DealsGreen) }
            },
            dismissButton = {
                TextButton(
                    onClick = onRationaleDismiss,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("locationRationaleDismiss"),
                ) { Text("Not now", color = DealsMuted) }
            },
            modifier = Modifier.testTag("locationRationaleDialog"),
        )
    }

    if (state.showAlertConfirm) {
        AlertDialog(
            onDismissRequest = onAlertDismiss,
            title = { Text("Send emergency alert?") },
            text = { Text("Your trusted contacts will be alerted right away with your last saved location.") },
            confirmButton = {
                TextButton(
                    onClick = onAlertConfirm,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("confirmEmergencyAlert"),
                ) { Text("Send alert", color = EmergencyRed) }
            },
            dismissButton = {
                TextButton(
                    onClick = onAlertDismiss,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("cancelEmergencyAlert"),
                ) { Text("Cancel", color = DealsMuted) }
            },
            modifier = Modifier.testTag("emergencyAlertDialog"),
        )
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
                Text("No location saved yet", style = MaterialTheme.typography.titleMedium, color = DealsText)
                Text(
                    "Tap \"Update my location\" to save where you are now.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsMuted,
                )
            } else {
                Text(
                    formatUpdated(reading.recordedAt, now),
                    style = MaterialTheme.typography.titleMedium,
                    color = DealsText,
                    modifier = Modifier.testTag("lastKnownTime"),
                )
                formatAccuracy(reading.accuracyMeters)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = DealsMuted)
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
                        "Using approximate location",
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
): String {
    val at = Instant.ofEpochMilli(recordedAt).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val formatter = if (at.toLocalDate() == today) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    } else {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    }
    return "Updated " + formatter.withLocale(locale).format(at)
}

/** "Accurate to about 12 m", or null when the provider gave no accuracy. */
fun formatAccuracy(accuracyMeters: Double): String? =
    if (accuracyMeters > 0.0 && accuracyMeters.isFinite()) "Accurate to about ${accuracyMeters.roundToInt()} m" else null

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
