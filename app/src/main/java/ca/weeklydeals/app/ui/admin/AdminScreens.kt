package ca.weeklydeals.app.ui.admin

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import ca.weeklydeals.app.R
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.data.admin.AdminData
import ca.weeklydeals.app.data.admin.AlertEntry
import ca.weeklydeals.app.data.admin.AlertMedical
import ca.weeklydeals.app.data.admin.CaseCounts
import ca.weeklydeals.app.data.admin.CasePriority
import ca.weeklydeals.app.data.admin.CaseTier
import ca.weeklydeals.app.data.admin.LiveLocationEntry
import ca.weeklydeals.app.data.admin.StaffProfile
import ca.weeklydeals.app.data.admin.UserStatus
import ca.weeklydeals.app.data.admin.UserStatusEntry
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme

private val MinTouch = 48.dp
private const val MAP_HEIGHT_DP = 220

// ---------------------------------------------------------------- Gate screens

/** Shown to anything but a signed-in admin (35.5). Offers only Exit. */
@Composable
fun AdminBlockedScreen(onExit: () -> Unit, modifier: Modifier = Modifier) {
    CenteredPanel(modifier.testTag("adminBlocked")) {
        Text(stringResource(R.string.admin_not_available), style = MaterialTheme.typography.titleLarge, color = DealsText, modifier = Modifier.semantics { heading() })
        Text(
            stringResource(R.string.admin_not_available_detail),
            style = MaterialTheme.typography.bodyMedium,
            color = DealsMuted,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        PrimaryButton(stringResource(R.string.admin_exit), onExit, Modifier.testTag("adminExit"))
    }
}

@Composable
fun AdminCheckingScreen(onExit: () -> Unit, modifier: Modifier = Modifier) {
    val checkingAccount = stringResource(R.string.admin_checking_account)
    CenteredPanel(modifier.testTag("adminChecking")) {
        CircularProgressIndicator(color = DealsGreen, modifier = Modifier.semantics { contentDescription = checkingAccount })
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = onExit, modifier = Modifier.heightIn(min = MinTouch).testTag("adminExit")) { Text(stringResource(R.string.admin_exit), color = DealsGreen) }
    }
}

/** TOTP enrollment before the dashboard (35.1). The secret is shown on screen only. */
@Composable
fun AdminEnrollmentScreen(
    state: EnrollmentUiState,
    onConfirm: (String) -> Unit,
    onRetry: () -> Unit,
    onSkip: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sixDigitCode = stringResource(R.string.admin_six_digit_code)
    val preparingSetup = stringResource(R.string.admin_preparing_setup)
    var code by remember { mutableStateOf("") }
    val uriHandler = LocalUriHandler.current
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .testTag("adminMfaEnroll"),
    ) {
        Text(
            stringResource(R.string.admin_mfa_title),
            style = MaterialTheme.typography.titleLarge,
            color = DealsText,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.admin_mfa_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = DealsMuted,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )
        when {
            state.signInAgain -> {
                Text(
                    stringResource(R.string.admin_mfa_sign_in_again),
                    style = MaterialTheme.typography.bodyLarge,
                    color = DealsText,
                    modifier = Modifier.testTag("adminMfaSignInAgain"),
                )
                Button(
                    onClick = onExit,
                    modifier = Modifier.padding(top = 16.dp).heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.admin_exit)) }
            }
            state.secretKey != null -> {
                Text(stringResource(R.string.admin_setup_key), style = MaterialTheme.typography.labelLarge, color = DealsText)
                SelectionContainer {
                    Text(
                        state.secretKey,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyLarge,
                        color = DealsText,
                        modifier = Modifier.padding(vertical = 6.dp).testTag("adminMfaSecret"),
                    )
                }
                state.qrCodeUri?.let { uri ->
                    Text(stringResource(R.string.admin_setup_link), style = MaterialTheme.typography.labelLarge, color = DealsText, modifier = Modifier.padding(top = 8.dp))
                    SelectionContainer {
                        Text(uri, style = MaterialTheme.typography.bodySmall, color = DealsMuted, modifier = Modifier.padding(vertical = 6.dp))
                    }
                    OutlinedButton(
                        onClick = { runCatching { uriHandler.openUri(uri) } },
                        modifier = Modifier.heightIn(min = MinTouch),
                    ) { Text(stringResource(R.string.admin_authenticator_open), color = DealsGreen) }
                }
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter { c -> c in '0'..'9' }.take(AdminViewModel.CODE_LENGTH) },
                    label = { Text(sixDigitCode) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("adminMfaCode").semantics { contentDescription = sixDigitCode },
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    if (state.busy) stringResource(R.string.admin_checking) else stringResource(R.string.admin_confirm),
                    onClick = { onConfirm(code) },
                    modifier = Modifier.fillMaxWidth().testTag("adminMfaConfirm"),
                    enabled = !state.busy,
                )
            }
            state.startFailed -> PrimaryButton(stringResource(R.string.admin_retry), onRetry, Modifier.testTag("adminMfaRetry"))
            else -> CircularProgressIndicator(color = DealsGreen, modifier = Modifier.semantics { contentDescription = preparingSetup })
        }
        state.message?.let {
            Text(it.asString(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp).testTag("adminMfaMessage"))
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.optional) {
                TextButton(onClick = onSkip, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.admin_not_now), color = DealsGreen) }
            }
            TextButton(onClick = onExit, modifier = Modifier.heightIn(min = MinTouch).testTag("adminExit")) { Text(stringResource(R.string.admin_exit), color = DealsGreen) }
        }
    }
}

// ---------------------------------------------------------------- Dashboard (35.2–35.4)

/** Callbacks for the dashboard, grouped to keep the signature readable. */
data class DashboardActions(
    val onExit: () -> Unit = {},
    /** Opens the support inbox (#34); null hides the button. */
    val onOpenSupportInbox: (() -> Unit)? = null,
    val onSelectTab: (AdminTab) -> Unit = {},
    val onSelectUser: (String?) -> Unit = {},
    val onResolveAlert: (String) -> Unit = {},
    val onAssignMe: (String) -> Unit = {},
    val onAssignStaff: (survivorUid: String, staffUid: String) -> Unit = { _, _ -> },
    val onRetry: () -> Unit = {},
    val onSetUpSecondFactor: () -> Unit = {},
    val onDismissMessage: () -> Unit = {},
)

@Composable
fun AdminDashboardScreen(
    state: DashboardUiState,
    now: Long,
    actions: DashboardActions,
    modifier: Modifier = Modifier,
    mapContent: AdminMapContent = { pins, mapModifier -> AdminMap(pins, mapModifier) },
    /** The Check-ins tab (#128); null hides the tab. */
    checkInsContent: (@Composable () -> Unit)? = null,
    checkInsCount: Int = 0,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("adminDashboard"),
    ) {
        Surface(color = DealsGreen, contentColor = MaterialTheme.colorScheme.onPrimary) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.admin_dashboard),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                actions.onOpenSupportInbox?.let { openInbox ->
                    TextButton(onClick = openInbox, modifier = Modifier.heightIn(min = MinTouch).testTag("adminSupportInbox")) {
                        Text(stringResource(R.string.admin_support_inbox), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
                TextButton(onClick = actions.onExit, modifier = Modifier.heightIn(min = MinTouch).testTag("adminExit")) {
                    Text(stringResource(R.string.admin_exit), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (state.secondFactorOff) {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer).padding(horizontal = 16.dp, vertical = 4.dp).testTag("adminMfaOffBanner"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.admin_mfa_off),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = actions.onSetUpSecondFactor, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.admin_setup), color = DealsGreen) }
            }
        }
        state.message?.let { message ->
            Row(
                Modifier.fillMaxWidth().background(DealsSoftGreen).padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(message.asString(), style = MaterialTheme.typography.bodyMedium, color = DealsText, modifier = Modifier.weight(1f).testTag("adminMessage"))
                TextButton(onClick = actions.onDismissMessage, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.admin_ok), color = DealsGreen) }
            }
        }
        when {
            state.loadError -> LoadError(actions.onRetry)
            state.selectedUid != null -> UserDetail(state, now, actions, mapContent)
            else -> {
                if (!state.loading) CaseCountsRow(state.counts)
                val tabs = AdminTab.entries.filter { it != AdminTab.CheckIns || checkInsContent != null }
                PrimaryTabRow(selectedTabIndex = tabs.indexOf(state.tab), containerColor = MaterialTheme.colorScheme.surface, contentColor = DealsGreen) {
                    tabs.forEach { tab ->
                        val label = when (tab) {
                            AdminTab.Users -> stringResource(R.string.admin_users_count, state.users.size)
                            AdminTab.Alerts -> stringResource(R.string.admin_alerts_count, state.alerts.size)
                            AdminTab.CheckIns -> stringResource(R.string.intake_tab, checkInsCount)
                        }
                        Tab(
                            selected = state.tab == tab,
                            onClick = { actions.onSelectTab(tab) },
                            text = { Text(label) },
                            modifier = Modifier.heightIn(min = MinTouch).testTag("adminTab_${tab.name}"),
                        )
                    }
                }
                if (state.loading) {
                    val loadingDescription = stringResource(R.string.admin_loading)
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = DealsGreen, modifier = Modifier.semantics { contentDescription = loadingDescription })
                    }
                } else when (state.tab) {
                    AdminTab.Users -> UsersList(state, now, actions)
                    AdminTab.Alerts -> AlertsTab(state, now, actions, mapContent)
                    AdminTab.CheckIns -> checkInsContent?.invoke()
                }
            }
        }
    }
}

@Composable
private fun LoadError(onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(24.dp).testTag("adminLoadError"), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.admin_load_failed), style = MaterialTheme.typography.titleMedium, color = DealsText)
        Text(
            stringResource(R.string.admin_load_failed_detail),
            style = MaterialTheme.typography.bodyMedium,
            color = DealsMuted,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        PrimaryButton(stringResource(R.string.admin_retry), onRetry)
    }
}

@Composable
private fun UsersList(state: DashboardUiState, now: Long, actions: DashboardActions) {
    if (state.users.isEmpty()) {
        EmptyText(stringResource(R.string.admin_no_users))
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag("adminUserList")) {
        items(state.users, key = { it.uid }) { user ->
            UserRow(
                user = user,
                staff = state.staff[user.assignedStaffUid],
                now = now,
                priority = state.priorities[user.uid],
                activeAlert = state.activeAlertFor(user.uid),
                onClick = { actions.onSelectUser(user.uid) },
            )
            HorizontalDivider(color = DealsBorder)
        }
    }
}

@Composable
private fun UserRow(
    user: UserStatusEntry,
    staff: StaffProfile?,
    now: Long,
    priority: CasePriority?,
    activeAlert: AlertUiModel?,
    onClick: () -> Unit,
) {
    val label = shortUserLabel(user.uid)
    val tier = priority?.tier ?: CaseTier.QUIET
    val active = tier == CaseTier.ACTIVE_ALERT
    // Active cases stand out (62.3); theme colours keep the contrast in dark mode too.
    val background = if (active) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.background
    val strong = if (active) MaterialTheme.colorScheme.onErrorContainer else DealsText
    val muted = if (active) MaterialTheme.colorScheme.onErrorContainer else DealsMuted
    Row(
        Modifier
            .fillMaxWidth()
            .background(background)
            .heightIn(min = 64.dp)
            .clickable(onClickLabel = stringResource(R.string.admin_open_details), onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("adminUserRow_${user.uid}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = strong)
            val alertAt = activeAlert?.alert?.createdAt ?: priority?.lastAlertAt
            when {
                active && alertAt != null -> Text(
                    stringResource(R.string.admin_case_active, lastSeen(alertAt, now)),
                    style = MaterialTheme.typography.bodySmall,
                    color = strong,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("adminCaseTier_${user.uid}"),
                )
                active -> Text(
                    stringResource(R.string.admin_active_alert),
                    style = MaterialTheme.typography.bodySmall,
                    color = strong,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("adminCaseTier_${user.uid}"),
                )
                tier == CaseTier.RECENT_ALERT && alertAt != null -> Text(
                    stringResource(R.string.admin_case_recent, lastSeen(alertAt, now)),
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsText,
                    modifier = Modifier.testTag("adminCaseTier_${user.uid}"),
                )
            }
            Text(stringResource(R.string.admin_last_seen, lastSeen(user.lastSeenAt, now)), style = MaterialTheme.typography.bodySmall, color = muted)
            Text(
                staffLine(user.assignedStaffUid, staff),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            StatusChip(user.status, Modifier.testTag("adminStatus_${user.uid}"))
            if (activeAlert?.medical != null) {
                MedicalBadge(Modifier.padding(top = 4.dp).testTag("adminMedicalBadge_${user.uid}"))
            }
        }
    }
}

/** Open alerts, users in danger and users active this week (62.2). */
@Composable
private fun CaseCountsRow(counts: CaseCounts) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).testTag("adminCaseCounts"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CountTile(
            label = stringResource(R.string.admin_count_open_alerts),
            value = counts.openAlerts.toString(),
            urgent = counts.openAlerts > 0,
            modifier = Modifier.weight(1f).testTag("adminCountOpenAlerts"),
        )
        CountTile(
            label = stringResource(R.string.admin_count_in_danger),
            value = counts.inDanger.toString(),
            urgent = counts.inDanger > 0,
            modifier = Modifier.weight(1f).testTag("adminCountInDanger"),
        )
        CountTile(
            label = stringResource(R.string.admin_count_active_week),
            value = stringResource(R.string.admin_count_of_total, counts.activeThisWeek, counts.totalUsers),
            urgent = false,
            modifier = Modifier.weight(1f).testTag("adminCountActiveWeek"),
        )
    }
}

@Composable
private fun CountTile(label: String, value: String, urgent: Boolean, modifier: Modifier = Modifier) {
    val background = if (urgent) MaterialTheme.colorScheme.errorContainer else DealsSoftGreen
    val foreground = if (urgent) MaterialTheme.colorScheme.onErrorContainer else DealsGreen
    val description = stringResource(R.string.admin_count_description, label, value)
    Column(
        modifier
            .background(background, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = foreground)
        Text(label, style = MaterialTheme.typography.labelMedium, color = foreground)
    }
}

@Composable
private fun MedicalBadge(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.admin_medical_badge),
        color = MaterialTheme.colorScheme.onError,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .background(MaterialTheme.colorScheme.error, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** The newest active alert's time, position and medical details, first on the case page (62.3). */
@Composable
private fun EmergencyCard(model: AlertUiModel, now: Long) {
    val onCard = MaterialTheme.colorScheme.onErrorContainer
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
            .padding(12.dp)
            .testTag("adminEmergencyCard"),
    ) {
        Text(
            stringResource(R.string.admin_emergency_info),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = onCard,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.admin_sent, lastSeen(model.alert.createdAt, now)), style = MaterialTheme.typography.bodyMedium, color = onCard)
        val position = model.position
        Text(
            when {
                position == null -> stringResource(R.string.admin_no_location)
                model.fromLiveLocation -> stringResource(R.string.admin_location_last_shared, AdminFormat.coordinates(position).asString(), updated(position.recordedAt, now))
                isOlderThanAlert(position, model.alert) -> stringResource(R.string.admin_location_last_known, AdminFormat.coordinates(position).asString(), updated(position.recordedAt, now))
                else -> stringResource(R.string.admin_location_at_alert, AdminFormat.coordinates(position).asString())
            },
            style = MaterialTheme.typography.bodyMedium,
            color = onCard,
        )
        val medical = model.medical
        if (medical == null) {
            Text(
                stringResource(R.string.admin_medical_none),
                style = MaterialTheme.typography.bodyMedium,
                color = onCard,
                modifier = Modifier.padding(top = 8.dp).testTag("adminMedicalNone"),
            )
        } else {
            MedicalFields(medical, onCard)
        }
        Text(stringResource(R.string.admin_medical_scope), style = MaterialTheme.typography.bodySmall, color = onCard, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun MedicalFields(medical: AlertMedical, color: androidx.compose.ui.graphics.Color) {
    Column(Modifier.padding(top = 8.dp).testTag("adminMedicalFields")) {
        listOf(
            R.string.admin_medical_allergies to medical.allergies,
            R.string.admin_medical_conditions to medical.conditions,
            R.string.admin_medical_medications to medical.medications,
            R.string.admin_medical_notes to medical.notes,
        ).forEach { (label, value) ->
            if (!value.isNullOrBlank()) {
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = color)
                Text(value, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
    }
}

@Composable
private fun staffLine(assignedUid: String?, staff: StaffProfile?): String = when {
    assignedUid == null -> stringResource(R.string.admin_no_staff)
    staff != null -> stringResource(R.string.admin_staff_name, staff.displayName.ifBlank { stringResource(R.string.admin_unnamed) })
    else -> stringResource(R.string.admin_staff_unavailable)
}

@Composable
fun StatusChip(status: UserStatus, modifier: Modifier = Modifier) {
    val (background, foreground) = when (status) {
        UserStatus.IN_DANGER -> MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.onError
        UserStatus.SAFE -> DealsSoftGreen to DealsGreen
        UserStatus.UNKNOWN -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val label = AdminFormat.statusLabel(status).asString()
    val description = stringResource(R.string.admin_status_description, label)
    Text(
        label,
        color = foreground,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .semantics { contentDescription = description }
            .background(background, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun AlertsTab(state: DashboardUiState, now: Long, actions: DashboardActions, mapContent: AdminMapContent) {
    val pins = state.alerts.mapNotNull { model ->
        model.position?.let { MapPin(model.alert.id, shortUserLabel(model.alert.survivorUid), it.latitude, it.longitude) }
    }
    Column(Modifier.fillMaxSize()) {
        if (pins.isNotEmpty()) {
            mapContent(pins, Modifier.fillMaxWidth().height(MAP_HEIGHT_DP.dp).testTag("adminAlertsMap"))
        }
        if (state.alerts.isEmpty()) {
            EmptyText(stringResource(R.string.admin_no_alerts))
            return
        }
        LazyColumn(Modifier.fillMaxSize().testTag("adminAlertList")) {
            items(state.alerts, key = { it.alert.id }) { model ->
                AlertRow(model, now, busy = model.alert.id in state.busyKeys, actions)
                HorizontalDivider(color = DealsBorder)
            }
        }
    }
}

@Composable
private fun AlertRow(model: AlertUiModel, now: Long, busy: Boolean, actions: DashboardActions) {
    val alert: AlertEntry = model.alert
    val label = shortUserLabel(alert.survivorUid)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.admin_open_user_details)) { actions.onSelectUser(alert.survivorUid) }
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("adminAlertRow_${alert.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = DealsText)
            Text(
                stringResource(R.string.admin_sent, lastSeen(alert.createdAt, now)),
                style = MaterialTheme.typography.bodySmall,
                color = DealsMuted,
            )
            val position = model.position
            Text(
                when {
                    position == null -> stringResource(R.string.admin_no_location)
                    model.fromLiveLocation -> stringResource(R.string.admin_location_last_shared, AdminFormat.coordinates(position).asString(), updated(position.recordedAt, now))
                    isOlderThanAlert(position, alert) -> stringResource(R.string.admin_location_last_known, AdminFormat.coordinates(position).asString(), updated(position.recordedAt, now))
                    else -> stringResource(R.string.admin_location_at_alert, AdminFormat.coordinates(position).asString())
                },
                style = MaterialTheme.typography.bodySmall,
                color = DealsMuted,
                modifier = Modifier.testTag("adminAlertLocation_${alert.id}"),
            )
        }
        Button(
            onClick = { actions.onResolveAlert(alert.id) },
            enabled = !busy,
            modifier = Modifier.heightIn(min = MinTouch).testTag("adminResolve_${alert.id}"),
            colors = ButtonDefaults.buttonColors(containerColor = DealsGreen, contentColor = MaterialTheme.colorScheme.onPrimary),
        ) { Text(if (busy) stringResource(R.string.admin_resolving) else stringResource(R.string.admin_resolve)) }
    }
}

@Composable
private fun UserDetail(state: DashboardUiState, now: Long, actions: DashboardActions, mapContent: AdminMapContent) {
    val uid = state.selectedUid ?: return
    val user = state.selectedUser
    val assigned = user?.assignedStaffUid
    val staff = assigned?.let { state.staff[it] }
    val assignBusy = AdminViewModel.assignKey(uid) in state.busyKeys
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("adminUserDetail"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { actions.onSelectUser(null) }, modifier = Modifier.heightIn(min = MinTouch).testTag("adminDetailBack")) {
                Text(stringResource(R.string.admin_back), color = DealsGreen)
            }
            Text(
                shortUserLabel(uid),
                style = MaterialTheme.typography.titleLarge,
                color = DealsText,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            StatusChip(user?.status ?: UserStatus.UNKNOWN, Modifier.testTag("adminStatus_$uid"))
        }
        Text(
            stringResource(R.string.admin_last_seen, lastSeen(user?.lastSeenAt, now)),
            style = MaterialTheme.typography.bodyMedium,
            color = DealsMuted,
            modifier = Modifier.padding(top = 4.dp),
        )
        state.activeAlertFor(uid)?.let { model -> EmergencyCard(model, now) }
        user?.activeAlertId?.let { alertId ->
            val busy = alertId in state.busyKeys
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.admin_active_alert), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Button(
                    onClick = { actions.onResolveAlert(alertId) },
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = MinTouch).testTag("adminResolve_$alertId"),
                    colors = ButtonDefaults.buttonColors(containerColor = DealsGreen, contentColor = MaterialTheme.colorScheme.onPrimary),
                ) { Text(if (busy) stringResource(R.string.admin_resolving) else stringResource(R.string.admin_resolve)) }
            }
        }

        SectionTitle(stringResource(R.string.admin_assigned_staff))
        StaffCard(
            assignedUid = assigned,
            staff = staff,
            allStaff = state.staff.values.sortedBy { it.displayName },
            canAssignMe = state.adminUid in state.staff && assigned != state.adminUid,
            busy = assignBusy,
            onAssignMe = { actions.onAssignMe(uid) },
            onAssign = { staffUid -> actions.onAssignStaff(uid, staffUid) },
        )

        SectionTitle(stringResource(R.string.admin_shared_location))
        LocationCard(state.selectedLocation, state.selectedLocationError, now, mapContent)
    }
}

@Composable
private fun StaffCard(
    assignedUid: String?,
    staff: StaffProfile?,
    allStaff: List<StaffProfile>,
    canAssignMe: Boolean,
    busy: Boolean,
    onAssignMe: () -> Unit,
    onAssign: (String) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    InfoCard(Modifier.testTag("adminStaffCard")) {
        when {
            staff != null -> {
                Text(staff.displayName.ifBlank { stringResource(R.string.admin_unnamed) }, style = MaterialTheme.typography.titleMedium, color = DealsText)
                if (staff.title.isNotBlank()) Text(staff.title, style = MaterialTheme.typography.bodyMedium, color = DealsMuted)
                if (staff.phone.isNotBlank()) Text(stringResource(R.string.admin_phone, staff.phone), style = MaterialTheme.typography.bodyMedium, color = DealsText)
                if (staff.email.isNotBlank()) Text(stringResource(R.string.admin_email, staff.email), style = MaterialTheme.typography.bodyMedium, color = DealsText)
            }
            assignedUid != null -> Text(stringResource(R.string.admin_assigned_no_profile), color = DealsMuted)
            else -> Text(stringResource(R.string.admin_no_staff_detail), color = DealsMuted)
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canAssignMe) {
                PrimaryButton(if (busy) stringResource(R.string.admin_assigning) else stringResource(R.string.admin_assign_me), onAssignMe, Modifier.testTag("adminAssignMe"), enabled = !busy)
            }
            Box {
                OutlinedButton(
                    onClick = { menuOpen = true },
                    enabled = !busy && allStaff.isNotEmpty(),
                    modifier = Modifier.heightIn(min = MinTouch).testTag("adminAssignOther"),
                ) { Text(if (assignedUid == null) stringResource(R.string.admin_assign_staff) else stringResource(R.string.admin_change), color = DealsGreen) }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    allStaff.forEach { profile ->
                        DropdownMenuItem(
                            text = { Text(listOf(profile.displayName, profile.title).filter(String::isNotBlank).joinToString(" · ").ifBlank { stringResource(R.string.admin_unnamed) }) },
                            onClick = {
                                menuOpen = false
                                onAssign(profile.uid)
                            },
                            modifier = Modifier.testTag("adminStaffOption_${profile.uid}"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LocationCard(location: LiveLocationEntry?, error: Boolean, now: Long, mapContent: AdminMapContent) {
    InfoCard(Modifier.testTag("adminLocationCard")) {
        when {
            error -> Text(stringResource(R.string.admin_location_failed), color = MaterialTheme.colorScheme.error)
            location == null -> Text(stringResource(R.string.admin_location_not_sharing), color = DealsMuted, modifier = Modifier.testTag("adminLocationText"))
            else -> {
                val reading: LocationReading = location.reading
                mapContent(
                    listOf(MapPin(location.uid, shortUserLabel(location.uid), reading.latitude, reading.longitude)),
                    Modifier.fillMaxWidth().height(MAP_HEIGHT_DP.dp).testTag("adminUserMap"),
                )
                // Always shown as text too: the map is blank without a Maps key.
                Text(
                    AdminFormat.coordinates(reading).asString(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = DealsText,
                    modifier = Modifier.padding(top = 8.dp).testTag("adminLocationText"),
                )
                Text(
                    updated(reading.recordedAt, now),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsMuted,
                    modifier = Modifier.testTag("adminLocationUpdated"),
                )
            }
        }
    }
}

/**
 * The alert's position was taken well before the alert: the phone's last known fix or the last
 * shared position (design doc 3.1.1), so its age is shown rather than "At alert".
 */
internal fun isOlderThanAlert(position: LocationReading, alert: AlertEntry): Boolean =
    position.recordedAt in 1 until alert.createdAt - STALE_POSITION_MS

private const val STALE_POSITION_MS = 60_000L

@Composable
private fun shortUserLabel(uid: String): String = stringResource(R.string.admin_user_label, uid.takeLast(4))

@Composable
private fun lastSeen(epochMs: Long?, now: Long): String =
    AdminFormat.lastSeen(epochMs, now, locale = LocalConfiguration.current.locales[0]).asString()

@Composable
private fun updated(epochMs: Long, now: Long): String =
    AdminFormat.updated(epochMs, now, locale = LocalConfiguration.current.locales[0]).asString()

// ---------------------------------------------------------------- Small parts

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = DealsText,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
private fun InfoCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, DealsBorder),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(text, color = DealsMuted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp))
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = MinTouch),
        colors = ButtonDefaults.buttonColors(containerColor = DealsGreen, contentColor = MaterialTheme.colorScheme.onPrimary),
    ) { Text(text) }
}

@Composable
private fun CenteredPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun DashboardPreview() {
    val now = 1_760_000_000_000L
    WeeklyDealsTheme {
        AdminDashboardScreen(
            state = DashboardUiState(
                adminUid = "admin1",
                loading = false,
                users = listOf(
                    UserStatusEntry("survivor-a1b2", UserStatus.IN_DANGER, now - 120_000, "alert1", "admin1"),
                    UserStatusEntry("survivor-c3d4", UserStatus.SAFE, now - 7_200_000, null, null),
                    UserStatusEntry("survivor-e5f6", UserStatus.UNKNOWN, null, null, null),
                ),
                staff = mapOf("admin1" to StaffProfile("admin1", "Jordan Lee", "Case worker", "+1 403 555 0100", "jordan@example.org")),
                secondFactorOff = true,
            ),
            now = now,
            actions = DashboardActions(),
            mapContent = { _, m -> Box(m.background(DealsSoftGreen)) },
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BlockedPreview() {
    WeeklyDealsTheme { AdminBlockedScreen(onExit = {}) }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun EnrollmentPreview() {
    WeeklyDealsTheme {
        AdminEnrollmentScreen(
            state = EnrollmentUiState(secretKey = "JBSWY3DPEHPK3PXP", qrCodeUri = "otpauth://totp/Weekly%20Deals:admin?secret=JBSWY3DPEHPK3PXP"),
            onConfirm = {}, onRetry = {}, onSkip = {}, onExit = {},
        )
    }
}
