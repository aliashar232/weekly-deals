package ca.weeklydeals.app.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.data.admin.AdminRepository
import ca.weeklydeals.app.data.auth.AdminMfaRepository
import ca.weeklydeals.app.data.auth.AuthState
import kotlinx.coroutines.delay

/**
 * Entry to the admin dashboard (backlog 35.1–35.5). Reached only after an admin signs in.
 * It must show nothing but a block screen unless [authState] is a signed-in admin, and must
 * require TOTP enrollment before the dashboard when [mfa] says a second factor is required.
 */
@Composable
fun AdminRoute(
    authState: AuthState,
    repository: AdminRepository,
    mfa: AdminMfaRepository,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    /** Opens the support inbox (#34); null hides the button. */
    onOpenSupportInbox: (() -> Unit)? = null,
    medicalAlertsContent: (@Composable (() -> Unit) -> Unit)? = null,
    /** WWF check-in intakes (#128); null hides the Check-ins tab. */
    intakeRepository: ca.weeklydeals.app.data.checkin.IntakeRepository? = null,
    /** True while [intakeRepository] is the fictional fake, so the tab says so. */
    intakeIsSample: Boolean = false,
) {
    val viewModel: AdminViewModel = viewModel(key = ADMIN_VIEW_MODEL_KEY) { AdminViewModel(repository, mfa) }
    LaunchedEffect(authState) { viewModel.onAuthState(authState) }
    // The ViewModel outlives this screen (activity scope): stop every listener when it closes.
    DisposableEffect(viewModel) { onDispose { viewModel.stop() } }

    // Checked here too, so a non-admin never sees anything else even for one frame.
    if (!authState.isAdmin()) {
        AdminBlockedScreen(onExit = onExit, modifier = modifier)
        return
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (state.gate) {
        AdminGate.Blocked, AdminGate.Checking -> AdminCheckingScreen(onExit = onExit, modifier = modifier)
        AdminGate.Enrollment -> AdminEnrollmentScreen(
            state = state.enrollment,
            onConfirm = viewModel::confirmEnrollment,
            onRetry = viewModel::retryEnrollment,
            onSkip = viewModel::skipEnrollment,
            onExit = onExit,
            modifier = modifier,
        )
        AdminGate.Dashboard -> {
            val staffId = (authState as? AuthState.SignedIn)?.uid.orEmpty()
            val intakeQueue: IntakeQueueViewModel? = intakeRepository?.let { intakes ->
                viewModel(key = "$INTAKE_VIEW_MODEL_KEY:$staffId") { IntakeQueueViewModel(intakes, staffId, intakeIsSample) }
            }
            // Same lifetime as the admin listeners: stop and forget intakes when the dashboard closes.
            DisposableEffect(intakeQueue) {
                intakeQueue?.start()
                onDispose { intakeQueue?.stop() }
            }
            val intakeState = intakeQueue?.state?.collectAsStateWithLifecycle()?.value
            val now by produceState(System.currentTimeMillis()) {
                while (true) {
                    delay(CLOCK_TICK_MS)
                    value = System.currentTimeMillis()
                }
            }
            BackHandler(enabled = state.dashboard.selectedUid != null) { viewModel.selectUser(null) }
            BackHandler(enabled = intakeState?.selectedId != null && state.dashboard.tab == AdminTab.CheckIns) { intakeQueue?.select(null) }
            var showMedical by remember { mutableStateOf(false) }
            if (showMedical && medicalAlertsContent != null) {
                BackHandler { showMedical = false }
                medicalAlertsContent { showMedical = false }
            } else Column(Modifier.fillMaxSize()) {
            medicalAlertsContent?.let { TextButton(onClick = { showMedical = true }) { Text("Active alert medical information") } }
            AdminDashboardScreen(
                state = state.dashboard,
                now = now,
                actions = DashboardActions(
                    onExit = onExit,
                    onOpenSupportInbox = onOpenSupportInbox,
                    onSelectTab = viewModel::selectTab,
                    onSelectUser = viewModel::selectUser,
                    onResolveAlert = viewModel::resolveAlert,
                    onAssignMe = viewModel::assignMe,
                    onAssignStaff = viewModel::assignStaff,
                    onRetry = viewModel::retryLoad,
                    onSetUpSecondFactor = viewModel::beginOptionalEnrollment,
                    onDismissMessage = viewModel::dismissMessage,
                ),
                modifier = modifier,
                checkInsContent = if (intakeQueue != null && intakeState != null) ({
                    IntakeQueueTab(
                        state = intakeState,
                        now = now,
                        staffId = staffId,
                        staffNames = state.dashboard.staff.mapValues { it.value.displayName },
                        actions = IntakeQueueActions(
                            onSelect = intakeQueue::select,
                            onClaim = intakeQueue::claim,
                            onMarkContacted = intakeQueue::markContacted,
                            onClose = intakeQueue::close,
                            onRaiseTier = intakeQueue::raiseTier,
                            onRetry = intakeQueue::retry,
                            onDismissMessage = intakeQueue::dismissMessage,
                        ),
                    )
                }) else null,
                checkInsCount = intakeState?.intakes?.count { it.status != ca.weeklydeals.app.data.checkin.IntakeStatus.CLOSED } ?: 0,
            )
            }
        }
    }
}

private const val ADMIN_VIEW_MODEL_KEY = "admin"
private const val INTAKE_VIEW_MODEL_KEY = "intakeQueue"
private const val CLOCK_TICK_MS = 15_000L
