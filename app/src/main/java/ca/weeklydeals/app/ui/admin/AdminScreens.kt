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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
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
        Text("Not available", style = MaterialTheme.typography.titleLarge, color = DealsText, modifier = Modifier.semantics { heading() })
        Text(
            "This area isn't available for this account.",
            style = MaterialTheme.typography.bodyMedium,
            color = DealsMuted,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        PrimaryButton("Exit", onExit, Modifier.testTag("adminExit"))
    }
}

@Composable
fun AdminCheckingScreen(onExit: () -> Unit, modifier: Modifier = Modifier) {
    CenteredPanel(modifier.testTag("adminChecking")) {
        CircularProgressIndicator(color = DealsGreen, modifier = Modifier.semantics { contentDescription = "Checking account" })
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = onExit, modifier = Modifier.heightIn(min = MinTouch).testTag("adminExit")) { Text("Exit", color = DealsGreen) }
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
            "Set up two-step verification",
            style = MaterialTheme.typography.titleLarge,
            color = DealsText,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            "Add this account to an authenticator app (for example Google Authenticator), then enter the 6-digit code it shows.",
            style = MaterialTheme.typography.bodyMedium,
            color = DealsMuted,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )
        when {
            state.signInAgain -> {
                Text(
                    "Two-step verification is set up. Exit, then sign in again and enter the code from your authenticator app.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = DealsText,
                    modifier = Modifier.testTag("adminMfaSignInAgain"),
                )
                Button(
                    onClick = onExit,
                    modifier = Modifier.padding(top = 16.dp).heightIn(min = 48.dp),
                ) { Text("Exit") }
            }
            state.secretKey != null -> {
                Text("Setup key", style = MaterialTheme.typography.labelLarge, color = DealsText)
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
                    Text("Setup link", style = MaterialTheme.typography.labelLarge, color = DealsText, modifier = Modifier.padding(top = 8.dp))
                    SelectionContainer {
                        Text(uri, style = MaterialTheme.typography.bodySmall, color = DealsMuted, modifier = Modifier.padding(vertical = 6.dp))
                    }
                    OutlinedButton(
                        onClick = { runCatching { uriHandler.openUri(uri) } },
                        modifier = Modifier.heightIn(min = MinTouch),
                    ) { Text("Open in authenticator app", color = DealsGreen) }
                }
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter { c -> c in '0'..'9' }.take(AdminViewModel.CODE_LENGTH) },
                    label = { Text("6-digit code") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("adminMfaCode").semantics { contentDescription = "6-digit code" },
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    if (state.busy) "Checking…" else "Confirm",
                    onClick = { onConfirm(code) },
                    modifier = Modifier.fillMaxWidth().testTag("adminMfaConfirm"),
                    enabled = !state.busy,
                )
            }
            state.startFailed -> PrimaryButton("Retry", onRetry, Modifier.testTag("adminMfaRetry"))
            else -> CircularProgressIndicator(color = DealsGreen, modifier = Modifier.semantics { contentDescription = "Preparing set-up" })
        }
        state.message?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp).testTag("adminMfaMessage"))
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.optional) {
                TextButton(onClick = onSkip, modifier = Modifier.heightIn(min = MinTouch)) { Text("Not now", color = DealsGreen) }
            }
            TextButton(onClick = onExit, modifier = Modifier.heightIn(min = MinTouch).testTag("adminExit")) { Text("Exit", color = DealsGreen) }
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
) {
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("adminDashboard"),
    ) {
        Surface(color = DealsGreen, contentColor = Color.White) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Admin dashboard",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                actions.onOpenSupportInbox?.let { openInbox ->
                    TextButton(onClick = openInbox, modifier = Modifier.heightIn(min = MinTouch).testTag("adminSupportInbox")) {
                        Text("Support inbox", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
                TextButton(onClick = actions.onExit, modifier = Modifier.heightIn(min = MinTouch).testTag("adminExit")) {
                    Text("Exit", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (state.secondFactorOff) {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer).padding(horizontal = 16.dp, vertical = 4.dp).testTag("adminMfaOffBanner"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Two-step verification is off in this environment",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = actions.onSetUpSecondFactor, modifier = Modifier.heightIn(min = MinTouch)) { Text("Set up", color = DealsGreen) }
            }
        }
        state.message?.let { message ->
            Row(
                Modifier.fillMaxWidth().background(DealsSoftGreen).padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(message, style = MaterialTheme.typography.bodyMedium, color = DealsText, modifier = Modifier.weight(1f).testTag("adminMessage"))
                TextButton(onClick = actions.onDismissMessage, modifier = Modifier.heightIn(min = MinTouch)) { Text("OK", color = DealsGreen) }
            }
        }
        when {
            state.loadError -> LoadError(actions.onRetry)
            state.selectedUid != null -> UserDetail(state, now, actions, mapContent)
            else -> {
                val tabs = AdminTab.entries
                PrimaryTabRow(selectedTabIndex = tabs.indexOf(state.tab), containerColor = MaterialTheme.colorScheme.surface, contentColor = DealsGreen) {
                    tabs.forEach { tab ->
                        val label = when (tab) {
                            AdminTab.Users -> "Users (${state.users.size})"
                            AdminTab.Alerts -> "Active alerts (${state.alerts.size})"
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
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = DealsGreen, modifier = Modifier.semantics { contentDescription = "Loading" })
                    }
                } else when (state.tab) {
                    AdminTab.Users -> UsersList(state, now, actions)
                    AdminTab.Alerts -> AlertsTab(state, now, actions, mapContent)
                }
            }
        }
    }
}

@Composable
private fun LoadError(onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(24.dp).testTag("adminLoadError"), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Could not load", style = MaterialTheme.typography.titleMedium, color = DealsText)
        Text(
            "Check your connection. If this keeps happening, exit and sign in again.",
            style = MaterialTheme.typography.bodyMedium,
            color = DealsMuted,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        PrimaryButton("Retry", onRetry)
    }
}

@Composable
private fun UsersList(state: DashboardUiState, now: Long, actions: DashboardActions) {
    if (state.users.isEmpty()) {
        EmptyText("No user accounts yet.")
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag("adminUserList")) {
        items(state.users, key = { it.uid }) { user ->
            UserRow(user, state.staff[user.assignedStaffUid], now, onClick = { actions.onSelectUser(user.uid) })
            HorizontalDivider(color = DealsBorder)
        }
    }
}

@Composable
private fun UserRow(user: UserStatusEntry, staff: StaffProfile?, now: Long, onClick: () -> Unit) {
    val label = AdminData.shortUserLabel(user.uid)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClickLabel = "Open details", onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("adminUserRow_${user.uid}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = DealsText)
            Text("Last seen ${AdminFormat.lastSeen(user.lastSeenAt, now)}", style = MaterialTheme.typography.bodySmall, color = DealsMuted)
            Text(
                staffLine(user.assignedStaffUid, staff),
                style = MaterialTheme.typography.bodySmall,
                color = DealsMuted,
            )
        }
        StatusChip(user.status, Modifier.testTag("adminStatus_${user.uid}"))
    }
}

private fun staffLine(assignedUid: String?, staff: StaffProfile?): String = when {
    assignedUid == null -> "No staff assigned"
    staff != null -> "Staff: ${staff.displayName.ifBlank { "Unnamed" }}"
    else -> "Staff: profile not set up"
}

@Composable
fun StatusChip(status: UserStatus, modifier: Modifier = Modifier) {
    val (background, foreground) = when (status) {
        UserStatus.IN_DANGER -> MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.onError
        UserStatus.SAFE -> DealsSoftGreen to DealsGreen
        UserStatus.UNKNOWN -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val label = AdminFormat.statusLabel(status)
    Text(
        label,
        color = foreground,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .semantics { contentDescription = "Status: $label" }
            .background(background, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun AlertsTab(state: DashboardUiState, now: Long, actions: DashboardActions, mapContent: AdminMapContent) {
    val pins = state.alerts.mapNotNull { model ->
        model.position?.let { MapPin(model.alert.id, AdminData.shortUserLabel(model.alert.survivorUid), it.latitude, it.longitude) }
    }
    Column(Modifier.fillMaxSize()) {
        if (pins.isNotEmpty()) {
            mapContent(pins, Modifier.fillMaxWidth().height(MAP_HEIGHT_DP.dp).testTag("adminAlertsMap"))
        }
        if (state.alerts.isEmpty()) {
            EmptyText("No active alerts.")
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
    val label = AdminData.shortUserLabel(alert.survivorUid)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open user details") { actions.onSelectUser(alert.survivorUid) }
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("adminAlertRow_${alert.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = DealsText)
            Text(
                "Sent ${AdminFormat.lastSeen(alert.createdAt, now)}",
                style = MaterialTheme.typography.bodySmall,
                color = DealsMuted,
            )
            val position = model.position
            Text(
                when {
                    position == null -> "No location"
                    model.fromLiveLocation -> "Last shared: ${AdminFormat.coordinates(position)} · ${AdminFormat.updated(position.recordedAt, now)}"
                    else -> "At alert: ${AdminFormat.coordinates(position)}"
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
            colors = ButtonDefaults.buttonColors(containerColor = DealsGreen, contentColor = Color.White),
        ) { Text(if (busy) "Resolving…" else "Resolve") }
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
                Text("‹ Back", color = DealsGreen)
            }
            Text(
                AdminData.shortUserLabel(uid),
                style = MaterialTheme.typography.titleLarge,
                color = DealsText,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            StatusChip(user?.status ?: UserStatus.UNKNOWN, Modifier.testTag("adminStatus_$uid"))
        }
        Text(
            "Last seen ${AdminFormat.lastSeen(user?.lastSeenAt, now)}",
            style = MaterialTheme.typography.bodyMedium,
            color = DealsMuted,
            modifier = Modifier.padding(top = 4.dp),
        )
        user?.activeAlertId?.let { alertId ->
            val busy = alertId in state.busyKeys
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Active alert", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Button(
                    onClick = { actions.onResolveAlert(alertId) },
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = MinTouch).testTag("adminResolve_$alertId"),
                    colors = ButtonDefaults.buttonColors(containerColor = DealsGreen, contentColor = Color.White),
                ) { Text(if (busy) "Resolving…" else "Resolve") }
            }
        }

        SectionTitle("Assigned support staff")
        StaffCard(
            assignedUid = assigned,
            staff = staff,
            allStaff = state.staff.values.sortedBy { it.displayName },
            canAssignMe = state.adminUid in state.staff && assigned != state.adminUid,
            busy = assignBusy,
            onAssignMe = { actions.onAssignMe(uid) },
            onAssign = { staffUid -> actions.onAssignStaff(uid, staffUid) },
        )

        SectionTitle("Last shared location")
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
                Text(staff.displayName.ifBlank { "Unnamed" }, style = MaterialTheme.typography.titleMedium, color = DealsText)
                if (staff.title.isNotBlank()) Text(staff.title, style = MaterialTheme.typography.bodyMedium, color = DealsMuted)
                if (staff.phone.isNotBlank()) Text("Phone: ${staff.phone}", style = MaterialTheme.typography.bodyMedium, color = DealsText)
                if (staff.email.isNotBlank()) Text("Email: ${staff.email}", style = MaterialTheme.typography.bodyMedium, color = DealsText)
            }
            assignedUid != null -> Text("Assigned, but their staff profile isn't set up.", color = DealsMuted)
            else -> Text("No staff assigned.", color = DealsMuted)
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canAssignMe) {
                PrimaryButton(if (busy) "Assigning…" else "Assign me", onAssignMe, Modifier.testTag("adminAssignMe"), enabled = !busy)
            }
            Box {
                OutlinedButton(
                    onClick = { menuOpen = true },
                    enabled = !busy && allStaff.isNotEmpty(),
                    modifier = Modifier.heightIn(min = MinTouch).testTag("adminAssignOther"),
                ) { Text(if (assignedUid == null) "Assign staff" else "Change", color = DealsGreen) }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    allStaff.forEach { profile ->
                        DropdownMenuItem(
                            text = { Text(listOf(profile.displayName, profile.title).filter(String::isNotBlank).joinToString(" · ").ifBlank { "Unnamed" }) },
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
            error -> Text("Could not load the location.", color = MaterialTheme.colorScheme.error)
            location == null -> Text("Not sharing location right now.", color = DealsMuted, modifier = Modifier.testTag("adminLocationText"))
            else -> {
                val reading: LocationReading = location.reading
                mapContent(
                    listOf(MapPin(location.uid, AdminData.shortUserLabel(location.uid), reading.latitude, reading.longitude)),
                    Modifier.fillMaxWidth().height(MAP_HEIGHT_DP.dp).testTag("adminUserMap"),
                )
                // Always shown as text too: the map is blank without a Maps key.
                Text(
                    AdminFormat.coordinates(reading),
                    style = MaterialTheme.typography.bodyLarge,
                    color = DealsText,
                    modifier = Modifier.padding(top = 8.dp).testTag("adminLocationText"),
                )
                Text(
                    AdminFormat.updated(reading.recordedAt, now),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsMuted,
                    modifier = Modifier.testTag("adminLocationUpdated"),
                )
            }
        }
    }
}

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
        colors = ButtonDefaults.buttonColors(containerColor = DealsGreen, contentColor = Color.White),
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
