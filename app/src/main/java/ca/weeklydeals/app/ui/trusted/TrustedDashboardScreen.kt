package ca.weeklydeals.app.ui.trusted

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.ui.components.DealsIcon
import ca.weeklydeals.app.ui.components.DealsSymbol
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsPanel
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import ca.weeklydeals.app.data.trusted.TrustedAlert
import ca.weeklydeals.app.data.trusted.TrustedAlertLocation
import ca.weeklydeals.app.data.trusted.TrustedAlertStatus
import ca.weeklydeals.app.data.trusted.TrustedLiveLocation
import ca.weeklydeals.app.ui.admin.AdminMap
import ca.weeklydeals.app.ui.admin.AdminMapContent
import ca.weeklydeals.app.ui.admin.MapPin
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Trusted-person dashboard (#10, #31.3, design doc 3.2.5.b). Trusted accounts use no cover app
 * (design doc 3.2.4), so this screen has no disguise and no Quick Exit.
 *
 * [onSelectPerson] opens a person's detail view; [onBack] returns from it to the list.
 * [mapContent] draws the live-location map; a slot so UI tests can swap out Google Maps.
 */
@Composable
fun TrustedDashboardScreen(
    state: TrustedDashboardUiState,
    onRefresh: () -> Unit,
    onSelectPerson: (pairingId: String) -> Unit,
    onBack: () -> Unit,
    onOpenMessages: (conversationId: String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    onAcknowledgeAlert: (alertId: String) -> Unit = {},
    onOpenDocuments: () -> Unit = {},
    medicalAlertsContent: (@Composable (() -> Unit) -> Unit)? = null,
    mapContent: AdminMapContent = { pins, mapModifier -> AdminMap(pins, mapModifier) },
) {
    var showMedical by remember { mutableStateOf(false) }
    if (showMedical && medicalAlertsContent != null) {
        BackHandler { showMedical = false }
        medicalAlertsContent { showMedical = false }
        return
    }
    val selected = state.selectedPerson
    BackHandler(enabled = selected != null, onBack = onBack)

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.trusted_people_support),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall,
                    color = DealsGreen,
                )
                TextButton(onClick = onSignOut, modifier = Modifier.testTag("trustedSignOut")) {
                    Text(stringResource(R.string.trusted_sign_out), color = DealsGreen)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (selected != null) {
                TextButton(onClick = onBack, modifier = Modifier.testTag("trustedBack")) {
                    Text(stringResource(R.string.trusted_back_everyone), color = DealsGreen)
                }
            } else {
                Text(
                    stringResource(R.string.trusted_connected_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsText,
                )
            }
        }
        medicalAlertsContent?.let { TextButton(onClick = { showMedical = true }) { Text("Active alert medical information") } }
        if (selected != null) {
            PersonDetail(person = selected, state = state, onOpenMessages = onOpenMessages,
                onAcknowledgeAlert = onAcknowledgeAlert, onRefresh = onRefresh, mapContent = mapContent,
                onOpenDocuments = onOpenDocuments)
        } else {
            ca.weeklydeals.app.ui.entries.OfflineNotes(null)
            PeopleList(state = state, onRefresh = onRefresh, onSelectPerson = onSelectPerson)
        }
    }
}

@Composable
private fun PeopleList(
    state: TrustedDashboardUiState,
    onRefresh: () -> Unit,
    onSelectPerson: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.trusted_connected_people), color = DealsText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    pluralStringResource(R.plurals.trusted_people_count, state.people.size, state.people.size),
                    color = DealsMuted,
                    fontSize = 12.sp,
                )
            }
            OutlinedButton(
                onClick = onRefresh,
                enabled = !state.loading,
                modifier = Modifier.testTag("trustedRefresh"),
            ) {
                Text(stringResource(if (state.loading) R.string.trusted_refreshing else R.string.trusted_refresh))
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            state.loading && state.people.isEmpty() -> PeopleLoading()
            state.error != null && state.people.isEmpty() -> PeopleError(state.error, onRefresh)
            state.people.isEmpty() -> PeopleEmpty()
            else -> state.people.forEach { person ->
                PersonCard(person = person, onClick = { onSelectPerson(person.pairingId) })
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun PersonCard(person: SupportedPersonUiModel, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button, onClick = onClick)
            .testTag("trustedPerson-${person.pairingId}"),
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(personLabel(person), color = DealsText, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    StatusChip(stringResource(R.string.trusted_connected))
                }
                Spacer(Modifier.height(4.dp))
                Text(lastSeenLabel(person.lastSeenMinutes), color = DealsMuted, fontSize = 12.sp)
            }
            DealsIcon(DealsSymbol.Arrow, DealsGreen, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PersonDetail(
    person: SupportedPersonUiModel,
    state: TrustedDashboardUiState,
    onOpenMessages: (String) -> Unit,
    onAcknowledgeAlert: (String) -> Unit,
    onRefresh: () -> Unit,
    mapContent: AdminMapContent,
    onOpenDocuments: () -> Unit = {},
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("trustedPersonDetail"),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, DealsBorder),
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        personLabel(person),
                        modifier = Modifier.weight(1f),
                        color = DealsText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    StatusChip(stringResource(R.string.trusted_connected))
                }
                Spacer(Modifier.height(6.dp))
                Text(lastSeenLabel(person.lastSeenMinutes), color = DealsMuted, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { onOpenMessages(person.conversationId) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("trustedMessage"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
                ) {
                    Text(stringResource(R.string.trusted_message))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenDocuments,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("trustedDocuments"),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(stringResource(R.string.documents_shared_with_me))
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        ca.weeklydeals.app.ui.entries.EnableOffline(person.conversationId, personLabel(person))
        LiveLocationSection(person, state.liveLocation, mapContent)
        Spacer(Modifier.height(18.dp))
        AlertsSection(state, person.survivorUid, onAcknowledgeAlert, onRefresh)
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.trusted_shared_heading), color = DealsText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.trusted_shared_explanation), color = DealsMuted, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        ca.weeklydeals.app.ui.entries.LocalSharedEntries.current?.let { store ->
            androidx.compose.runtime.key(person.conversationId) {
                ca.weeklydeals.app.ui.entries.PlanPanel(store.plans, person.conversationId, false)
                ca.weeklydeals.app.ui.entries.HelpRequestPanel(store.helpRequests, person.conversationId, false)
            }
        }
        ca.weeklydeals.app.ui.entries.ReceivedEntries(person.conversationId, person.survivorUid)
        if (person.sharedFields.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("trustedNothingShared"),
                shape = RoundedCornerShape(16.dp),
                color = DealsPanel,
                border = BorderStroke(1.dp, DealsBorder),
            ) {
                Text(
                    stringResource(R.string.trusted_nothing_shared),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                    color = DealsMuted,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            person.sharedFields.forEach { field ->
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("trustedShared-${field.key}"),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, DealsBorder),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(sharedFieldLabel(field), color = DealsMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(field.value, color = DealsText, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun StatusChip(label: String) {
    Surface(shape = CircleShape, color = DealsSoftGreen) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            color = DealsGreen,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun personLabel(person: SupportedPersonUiModel): String = stringResource(
    R.string.trusted_person_label,
    person.survivorUid.takeLast(4),
)

@Composable
private fun lastSeenLabel(minutes: Long?): String = when {
    minutes == null -> stringResource(R.string.trusted_last_seen_private)
    minutes < 1 -> stringResource(R.string.trusted_last_seen_now)
    minutes < 60 -> pluralStringResource(R.plurals.trusted_last_seen_minutes, minutes.toInt(), minutes)
    minutes < 24 * 60 -> pluralStringResource(R.plurals.trusted_last_seen_hours, (minutes / 60).toInt(), minutes / 60)
    else -> pluralStringResource(R.plurals.trusted_last_seen_days, (minutes / 1440).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), minutes / 1440)
}

@Composable
private fun sharedFieldLabel(field: SharedFieldUiModel): String = stringResource(field.labelRes)

@Composable
private fun AlertsSection(
    state: TrustedDashboardUiState,
    survivorUid: String,
    onAcknowledge: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    val alerts = state.alerts.filter { it.survivorUid == survivorUid }
    Text(stringResource(R.string.trusted_alerts_heading), color = DealsText,
        fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    when {
        state.alertsLoading -> Text(stringResource(R.string.trusted_alerts_loading), color = DealsMuted)
        state.alertsError -> {
            Text(stringResource(R.string.trusted_alerts_error), color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = onRefresh) { Text(stringResource(R.string.trusted_retry)) }
        }
        alerts.isEmpty() -> Text(stringResource(R.string.trusted_alerts_empty), color = DealsMuted)
        else -> alerts.forEach { alert ->
            AlertCard(alert, state.alertActions[alert.id], onAcknowledge)
            Spacer(Modifier.height(10.dp))
        }
    }
}

/**
 * How the alert arrived when the simulated satellite channel carried it (47.4), and its short
 * message. Always says "simulated": there is no real satellite link behind it (47.1).
 */
@Composable
private fun AlertSatelliteRow(alert: TrustedAlert) {
    if (alert.viaSimulatedSatellite) {
        Text(stringResource(R.string.trusted_alert_via_simulated_satellite), color = DealsText, fontSize = 13.sp,
            fontWeight = FontWeight.Medium, modifier = Modifier.testTag("trustedAlertSatellite-${alert.id}"))
    }
    alert.shortMessage?.let { message ->
        Text(stringResource(R.string.trusted_alert_short_message, message), color = DealsText, fontSize = 13.sp,
            modifier = Modifier.testTag("trustedAlertShortMessage-${alert.id}"))
    }
}

/** Where the survivor was when the alert went out (12.3), with a button to open it in a maps app. */
@Composable
private fun AlertLocationRow(alert: TrustedAlert) {
    val location = alert.location
    if (location == null) {
        Text(stringResource(R.string.trusted_alert_no_location), color = DealsMuted, fontSize = 12.sp,
            modifier = Modifier.testTag("trustedAlertNoLocation-${alert.id}"))
        return
    }
    val context = LocalContext.current
    val coordinates = alertCoordinates(location)
    val takenAt = location.recordedAt?.let { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)) }
    val text = if (location.lastShared && takenAt != null) {
        stringResource(R.string.trusted_alert_last_shared_location, coordinates, takenAt)
    } else if (location.lastKnown && takenAt != null) {
        stringResource(R.string.trusted_alert_last_known_location, coordinates, takenAt)
    } else {
        stringResource(R.string.trusted_alert_location, coordinates)
    }
    Text(text, color = DealsText, fontSize = 13.sp, modifier = Modifier.testTag("trustedAlertLocation-${alert.id}"))
    OutlinedButton(
        onClick = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, alertMapUri(location)))
            } catch (e: ActivityNotFoundException) {
                // No maps app; the coordinates above are still shown.
            }
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("trustedAlertOpenMap-${alert.id}"),
    ) { Text(stringResource(R.string.trusted_alert_open_map), color = DealsGreen) }
}

/** "53.54610, -113.49380 (±13 m)". */
internal fun alertCoordinates(location: TrustedAlertLocation): String =
    coordinates(location.latitude, location.longitude, location.accuracyMeters)

/** A geo: URI with a pin at the alert's position, understood by any installed maps app. */
internal fun alertMapUri(location: TrustedAlertLocation): Uri = mapUri(location.latitude, location.longitude)

/** The same text as [alertCoordinates], for a live position (#57). */
internal fun liveCoordinates(location: TrustedLiveLocation): String =
    coordinates(location.latitude, location.longitude, location.accuracyMeters)

private fun coordinates(latitude: Double, longitude: Double, accuracyMeters: Double): String {
    val point = String.format(Locale.US, "%.5f, %.5f", latitude, longitude)
    return if (accuracyMeters > 0) "$point (±${accuracyMeters.roundToInt()} m)" else point
}

private fun mapUri(latitude: Double, longitude: Double): Uri {
    val point = String.format(Locale.US, "%.6f,%.6f", latitude, longitude)
    return Uri.parse("geo:$point?q=$point")
}

/**
 * The selected survivor's live location (#57, design doc 3.2.5.b): a map, the coordinates as text
 * (the map is blank without a Maps key), when it was last updated, and a button to open a maps app.
 * Shows only that it is not shared when the survivor has not chosen this account or has stopped.
 */
@Composable
private fun LiveLocationSection(person: SupportedPersonUiModel, live: LiveLocationState, mapContent: AdminMapContent) {
    Text(stringResource(R.string.trusted_live_heading), color = DealsText,
        fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("trustedLiveLocation"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(Modifier.padding(14.dp)) {
            when (live) {
                LiveLocationState.Checking -> Text(stringResource(R.string.trusted_live_checking), color = DealsMuted,
                    fontSize = 13.sp, modifier = Modifier.testTag("trustedLiveChecking"))
                LiveLocationState.NotShared -> Text(stringResource(R.string.trusted_live_not_shared), color = DealsMuted,
                    fontSize = 13.sp, modifier = Modifier.testTag("trustedLiveNotShared"))
                is LiveLocationState.Shared -> LiveLocationDetails(person, live.location, mapContent)
            }
        }
    }
}

@Composable
private fun LiveLocationDetails(person: SupportedPersonUiModel, location: TrustedLiveLocation, mapContent: AdminMapContent) {
    val context = LocalContext.current
    mapContent(
        listOf(MapPin(person.pairingId, personLabel(person), location.latitude, location.longitude)),
        Modifier.fillMaxWidth().height(LIVE_MAP_HEIGHT_DP.dp).clip(RoundedCornerShape(10.dp)).testTag("trustedLiveMap"),
    )
    Spacer(Modifier.height(8.dp))
    Text(liveCoordinates(location), color = DealsText, fontSize = 14.sp,
        modifier = Modifier.testTag("trustedLiveCoordinates"))
    if (location.updatedAt > 0) {
        Text(
            stringResource(R.string.trusted_live_updated,
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(location.updatedAt))),
            color = DealsMuted, fontSize = 12.sp, modifier = Modifier.testTag("trustedLiveUpdated"),
        )
    }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, mapUri(location.latitude, location.longitude)))
            } catch (e: ActivityNotFoundException) {
                // No maps app; the coordinates above are still shown.
            }
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("trustedLiveOpenMap"),
    ) { Text(stringResource(R.string.trusted_alert_open_map), color = DealsGreen) }
}

private const val LIVE_MAP_HEIGHT_DP = 200

@Composable
private fun AlertCard(alert: TrustedAlert, action: AlertActionState?, onAcknowledge: (String) -> Unit) {
    val status = when (alert.status) {
        TrustedAlertStatus.ACTIVE -> R.string.trusted_alert_active
        TrustedAlertStatus.ACKNOWLEDGED -> R.string.trusted_alert_acknowledged
        TrustedAlertStatus.CANCELLED -> R.string.trusted_alert_cancelled
        TrustedAlertStatus.RESOLVED -> R.string.trusted_alert_resolved
    }
    val acknowledged = alert.acknowledgedByMe || action == AlertActionState.ACKNOWLEDGED
    Surface(modifier = Modifier.fillMaxWidth().testTag("trustedAlert-${alert.id}"),
        shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, DealsBorder)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(status), color = DealsText, fontWeight = FontWeight.SemiBold)
            if (alert.status == TrustedAlertStatus.CANCELLED && alert.falseAlarm) {
                Text(stringResource(R.string.trusted_alert_false_alarm), color = DealsMuted, fontSize = 13.sp,
                    modifier = Modifier.testTag("trustedAlertFalseAlarm-${alert.id}"))
            }
            Text(stringResource(R.string.trusted_alert_received,
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(alert.createdAt))),
                color = DealsMuted, fontSize = 12.sp)
            AlertSatelliteRow(alert)
            AlertLocationRow(alert)
            if (alert.status == TrustedAlertStatus.ACTIVE || alert.status == TrustedAlertStatus.ACKNOWLEDGED) {
                Button(onClick = { onAcknowledge(alert.id) }, enabled = !acknowledged && action != AlertActionState.SENDING,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("trustedAcknowledge-${alert.id}"),
                    colors = ButtonDefaults.buttonColors(containerColor = DealsGreen)) {
                    Text(stringResource(when {
                        acknowledged -> R.string.trusted_alert_acknowledged_by_you
                        action == AlertActionState.SENDING -> R.string.trusted_alert_sending
                        else -> R.string.trusted_alert_acknowledge
                    }))
                }
            }
            val feedback = when (action) {
                AlertActionState.ACKNOWLEDGED -> R.string.trusted_alert_acknowledged_success
                AlertActionState.UNAVAILABLE -> R.string.trusted_alert_unavailable
                AlertActionState.ERROR -> R.string.trusted_alert_acknowledge_error
                else -> null
            }
            feedback?.let {
                Text(stringResource(it), color = if (acknowledged) DealsGreen else MaterialTheme.colorScheme.error,
                    fontSize = 12.sp, modifier = Modifier.testTag("trustedAlertFeedback-${alert.id}"))
            }
        }
    }
}

@Composable
private fun PeopleLoading() {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 220.dp).testTag("trustedLoading"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = DealsGreen, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.trusted_loading), color = DealsMuted)
    }
}

@Composable
private fun PeopleError(message: UiText, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 220.dp).padding(20.dp).testTag("trustedError"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.trusted_load_title), color = DealsText, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(message.asString(), color = DealsMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onRetry, modifier = Modifier.testTag("trustedRetry")) {
            Text(stringResource(R.string.trusted_retry))
        }
    }
}

@Composable
private fun PeopleEmpty() {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("trustedEmpty"),
        shape = RoundedCornerShape(16.dp),
        color = DealsPanel,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.trusted_empty_title), color = DealsText, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.trusted_empty_description),
                color = DealsMuted,
                textAlign = TextAlign.Center,
                fontSize = 13.sp,
            )
        }
    }
}

private val previewPeople = listOf(
    SupportedPersonUiModel(
        pairingId = "pairing-1",
        conversationId = "conversation-1",
        survivorUid = "preview7f3a",
        lastSeenMinutes = 120,
        sharedFields = listOf(
            SharedFieldUiModel("situationSummary", R.string.trusted_field_situation, "Planning to move next month."),
            SharedFieldUiModel("documentsToGather", R.string.trusted_field_documents, "Passport, health card"),
        ),
    ),
    SupportedPersonUiModel(
        pairingId = "pairing-2",
        conversationId = "conversation-2",
        survivorUid = "preview91bc",
        sharedFields = emptyList(),
    ),
)

@Preview(name = "Trusted dashboard - list", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun TrustedDashboardListPreview() {
    WeeklyDealsTheme {
        TrustedDashboardScreen(
            state = TrustedDashboardUiState(people = previewPeople, loading = false),
            onRefresh = {}, onSelectPerson = {}, onBack = {}, onOpenMessages = {}, onSignOut = {},
        )
    }
}

@Preview(name = "Trusted dashboard - detail", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun TrustedDashboardDetailPreview() {
    WeeklyDealsTheme {
        TrustedDashboardScreen(
            state = TrustedDashboardUiState(
                people = previewPeople, loading = false, selectedPairingId = "pairing-1",
                liveLocation = LiveLocationState.Shared(TrustedLiveLocation(53.5461, -113.4938, 12.0, 1_760_000_000_000L)),
            ),
            onRefresh = {}, onSelectPerson = {}, onBack = {}, onOpenMessages = {}, onSignOut = {},
            mapContent = { _, m -> Box(m.background(DealsSoftGreen)) },
        )
    }
}

@Preview(name = "Trusted dashboard - empty", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun TrustedDashboardEmptyPreview() {
    WeeklyDealsTheme {
        TrustedDashboardScreen(
            state = TrustedDashboardUiState(loading = false),
            onRefresh = {}, onSelectPerson = {}, onBack = {}, onOpenMessages = {}, onSignOut = {},
        )
    }
}
