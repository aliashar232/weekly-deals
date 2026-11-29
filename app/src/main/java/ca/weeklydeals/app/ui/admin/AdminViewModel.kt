package ca.weeklydeals.app.ui.admin

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.admin.AdminData
import ca.weeklydeals.app.data.admin.AdminRepository
import ca.weeklydeals.app.data.admin.AlertEntry
import ca.weeklydeals.app.data.admin.AlertMedical
import ca.weeklydeals.app.data.admin.CaseCounts
import ca.weeklydeals.app.data.admin.CasePriority
import ca.weeklydeals.app.data.admin.CaseTier
import ca.weeklydeals.app.data.admin.LiveLocationEntry
import ca.weeklydeals.app.data.admin.StaffProfile
import ca.weeklydeals.app.data.admin.UserStatusEntry
import ca.weeklydeals.app.data.auth.AdminMfaRepository
import ca.weeklydeals.app.data.auth.AuthError
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.auth.TotpEnrollment
import ca.weeklydeals.app.data.location.LocationReading
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Which admin screen is showing (backlog 35.5 gate, 35.1 enrollment). */
enum class AdminGate { Blocked, Checking, Enrollment, Dashboard }

/** CheckIns (#128) is shown only when an intake repository is connected. */
enum class AdminTab { Users, Alerts, CheckIns }

data class EnrollmentUiState(
    val secretKey: String? = null,
    val qrCodeUri: String? = null,
    val busy: Boolean = false,
    val message: UiText? = null,
    /** Starting enrollment failed; the screen offers Retry. */
    val startFailed: Boolean = false,
    /** Chosen from the dashboard banner while not required, so it can be skipped. */
    val optional: Boolean = false,
    /**
     * Required enrollment finished. The current sign-in has no second factor yet, so Security
     * Rules would still deny dashboard reads: the admin must sign in again with the new code.
     */
    val signInAgain: Boolean = false,
)

/**
 * An active alert with the position to show (its own fix, or else the user's last shared location)
 * and the medical details attached to it, when the server has confirmed them (62.3).
 */
data class AlertUiModel(
    val alert: AlertEntry,
    val position: LocationReading?,
    val fromLiveLocation: Boolean,
    val medical: AlertMedical? = null,
)

data class DashboardUiState(
    val adminUid: String = "",
    val loading: Boolean = true,
    val loadError: Boolean = false,
    /** Most urgent first (62.1). */
    val users: List<UserStatusEntry> = emptyList(),
    val alerts: List<AlertUiModel> = emptyList(),
    val priorities: Map<String, CasePriority> = emptyMap(),
    val counts: CaseCounts = CaseCounts(),
    val staff: Map<String, StaffProfile> = emptyMap(),
    val tab: AdminTab = AdminTab.Users,
    val selectedUid: String? = null,
    val selectedLocation: LiveLocationEntry? = null,
    val selectedLocationError: Boolean = false,
    /** Signed in without a second factor because the environment does not require one. */
    val secondFactorOff: Boolean = false,
    /** Alert ids and `assign:<uid>` keys with a request running. */
    val busyKeys: Set<String> = emptySet(),
    val message: UiText? = null,
) {
    val selectedUser: UserStatusEntry? get() = users.firstOrNull { it.uid == selectedUid }

    fun tierOf(uid: String): CaseTier = priorities[uid]?.tier ?: CaseTier.QUIET

    /** The user's newest active alert, or null. [alerts] is already newest first. */
    fun activeAlertFor(uid: String): AlertUiModel? = alerts.firstOrNull { it.alert.survivorUid == uid }
}

data class AdminUiState(
    val gate: AdminGate = AdminGate.Blocked,
    val enrollment: EnrollmentUiState = EnrollmentUiState(),
    val dashboard: DashboardUiState = DashboardUiState(),
)

/** True only for a signed-in account whose token carries the admin role. */
fun AuthState.isAdmin(): Boolean = this is AuthState.SignedIn && role == Role.ADMIN

/**
 * Admin dashboard logic (backlog 35.1–35.5). Nothing is read from [repository] until
 * [onAuthState] reports a signed-in admin who has passed the second-factor check; any other auth
 * state cancels every subscription and shows the block screen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminViewModel(
    private val repository: AdminRepository,
    private val mfa: AdminMfaRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state = MutableStateFlow(AdminUiState())
    val state: StateFlow<AdminUiState> = _state.asStateFlow()

    private var adminUid: String? = null
    private var gateJob: Job? = null
    private var dataJob: Job? = null
    private var locationJob: Job? = null
    private var enrollment: TotpEnrollment? = null

    fun onAuthState(authState: AuthState) {
        if (!authState.isAdmin()) {
            block()
            return
        }
        val uid = (authState as AuthState.SignedIn).uid
        if (uid == adminUid) return
        block()
        adminUid = uid
        _state.value = AdminUiState(gate = AdminGate.Checking, dashboard = DashboardUiState(adminUid = uid))
        gateJob = viewModelScope.launch {
            val required = mfa.isSecondFactorRequired()
            val enrolled = mfa.hasSecondFactor()
            if (required && !enrolled) startEnrollment(optional = false) else openDashboard(secondFactorOff = !enrolled)
        }
    }

    /** Stops every listener and forgets the session, e.g. when the admin screen closes. */
    fun stop() = block()

    // ---- Enrollment (35.1) ----

    /** From the dashboard banner, when a second factor is optional in this environment. */
    fun beginOptionalEnrollment() {
        if (adminUid == null || _state.value.gate != AdminGate.Dashboard) return
        gateJob?.cancel()
        gateJob = viewModelScope.launch { startEnrollment(optional = true) }
    }

    fun retryEnrollment() {
        if (adminUid == null || _state.value.gate != AdminGate.Enrollment) return
        val optional = _state.value.enrollment.optional
        gateJob?.cancel()
        gateJob = viewModelScope.launch { startEnrollment(optional) }
    }

    fun confirmEnrollment(code: String) {
        val pending = enrollment ?: return
        val current = _state.value.enrollment
        if (current.busy) return
        val trimmed = code.trim()
        if (trimmed.length != CODE_LENGTH || !trimmed.all { it in '0'..'9' }) {
            _state.update { it.copy(enrollment = it.enrollment.copy(message = CODE_FORMAT)) }
            return
        }
        _state.update { it.copy(enrollment = it.enrollment.copy(busy = true, message = null)) }
        gateJob = viewModelScope.launch {
            when (val result = mfa.finishTotpEnrollment(pending, trimmed)) {
                is AuthResult.Success -> {
                    enrollment = null
                    if (current.optional) {
                        // Not required here, so the dashboard keeps working on this sign-in.
                        openDashboard(secondFactorOff = false)
                    } else {
                        _state.update { it.copy(enrollment = EnrollmentUiState(signInAgain = true)) }
                    }
                }
                is AuthResult.Failure -> _state.update {
                    it.copy(enrollment = it.enrollment.copy(busy = false, message = enrollmentMessage(result.error)))
                }
            }
        }
    }

    /** Skips enrollment; allowed only when it was optional. */
    fun skipEnrollment() {
        if (!_state.value.enrollment.optional || _state.value.gate != AdminGate.Enrollment) return
        gateJob?.cancel()
        enrollment = null
        _state.update { it.copy(gate = AdminGate.Dashboard, enrollment = EnrollmentUiState()) }
    }

    private suspend fun startEnrollment(optional: Boolean) {
        _state.update { it.copy(gate = AdminGate.Enrollment, enrollment = EnrollmentUiState(busy = true, optional = optional)) }
        when (val result = mfa.startTotpEnrollment()) {
            is AuthResult.Success -> {
                enrollment = result.value
                _state.update {
                    it.copy(
                        enrollment = EnrollmentUiState(
                            secretKey = result.value.sharedSecretKey,
                            qrCodeUri = result.value.qrCodeUri,
                            optional = optional,
                        ),
                    )
                }
            }
            is AuthResult.Failure -> _state.update {
                it.copy(enrollment = EnrollmentUiState(startFailed = true, message = START_FAILED, optional = optional))
            }
        }
    }

    // ---- Dashboard (35.2–35.4) ----

    private fun openDashboard(secondFactorOff: Boolean) {
        _state.update {
            it.copy(
                gate = AdminGate.Dashboard,
                enrollment = EnrollmentUiState(),
                dashboard = it.dashboard.copy(secondFactorOff = secondFactorOff),
            )
        }
        if (dataJob == null) subscribe()
    }

    fun retryLoad() {
        if (_state.value.gate != AdminGate.Dashboard) return
        dataJob?.cancel()
        dataJob = null
        subscribe()
        _state.value.dashboard.selectedUid?.let(::observeSelectedLocation)
    }

    private fun subscribe() {
        _state.update { it.copy(dashboard = it.dashboard.copy(loading = true, loadError = false)) }
        // The recent tier is extra: if its query fails, the dashboard still loads without it.
        val recent = repository.observeRecentAlerts(clock() - AdminData.RECENT_WINDOW_MS).catch { emit(emptyList()) }
        dataJob = viewModelScope.launch {
            combine(
                repository.observeUserStatuses(),
                alertsWithPositions(),
                repository.observeStaff(),
                recent,
            ) { users, alerts, staff, recentAlerts ->
                val now = clock()
                val active = alerts.map { it.alert }
                val priorities = AdminData.priorities(users, active, recentAlerts, now)
                DashboardData(
                    users = AdminData.sortByPriority(users, priorities),
                    alerts = alerts,
                    staff = staff,
                    priorities = priorities,
                    counts = AdminData.counts(users, active, priorities, now),
                )
            }
                .catch { _state.update { it.copy(dashboard = it.dashboard.copy(loading = false, loadError = true)) } }
                .collect { data ->
                    _state.update {
                        it.copy(
                            dashboard = it.dashboard.copy(
                                loading = false,
                                loadError = false,
                                users = data.users,
                                alerts = data.alerts,
                                staff = data.staff,
                                priorities = data.priorities,
                                counts = data.counts,
                            ),
                        )
                    }
                }
        }
    }

    private data class DashboardData(
        val users: List<UserStatusEntry>,
        val alerts: List<AlertUiModel>,
        val staff: Map<String, StaffProfile>,
        val priorities: Map<String, CasePriority>,
        val counts: CaseCounts,
    )

    // Each alert is pinned at the newer of its own fix and the user's last shared location, so the
    // pin follows a survivor who keeps sharing; an alert sent without a fix uses the shared one.
    // Medical details are read only for alerts in this active list, so a resolved alert's listener
    // stops at once (62.3); a failed read just shows no medical details.
    private fun alertsWithPositions(): Flow<List<AlertUiModel>> =
        repository.observeActiveAlerts().flatMapLatest { alerts ->
            val sorted = AdminData.sortAlerts(alerts)
            val uids = sorted.map { it.survivorUid }.distinct()
            if (uids.isEmpty()) {
                flowOf(emptyList())
            } else {
                val lives = combine(uids.map { uid -> repository.observeLiveLocation(uid).catch { emit(null) } }) { it.toList() }
                val medicals = combine(sorted.map { alert -> repository.observeAlertMedical(alert.id).catch { emit(null) } }) { it.toList() }
                combine(lives, medicals) { locations, medical ->
                    val byUid = uids.zip(locations).toMap()
                    sorted.mapIndexed { index, alert ->
                        val live = byUid[alert.survivorUid]?.reading
                        val own = alert.location
                        if (live != null && (own == null || live.recordedAt > own.recordedAt)) {
                            AlertUiModel(alert, live, fromLiveLocation = true, medical = medical[index])
                        } else {
                            AlertUiModel(alert, own, fromLiveLocation = false, medical = medical[index])
                        }
                    }
                }
            }
        }

    fun selectTab(tab: AdminTab) = _state.update { it.copy(dashboard = it.dashboard.copy(tab = tab)) }

    /** Opens a user's detail (live location, staff), or closes it with null. */
    fun selectUser(uid: String?) {
        if (_state.value.gate != AdminGate.Dashboard) return
        locationJob?.cancel()
        locationJob = null
        _state.update {
            it.copy(dashboard = it.dashboard.copy(selectedUid = uid, selectedLocation = null, selectedLocationError = false))
        }
        if (uid != null) observeSelectedLocation(uid)
    }

    private fun observeSelectedLocation(uid: String) {
        locationJob?.cancel()
        locationJob = viewModelScope.launch {
            repository.observeLiveLocation(uid)
                .catch { _state.update { it.copy(dashboard = it.dashboard.copy(selectedLocationError = true)) } }
                .collect { location ->
                    _state.update {
                        it.copy(dashboard = it.dashboard.copy(selectedLocation = location, selectedLocationError = false))
                    }
                }
        }
    }

    fun resolveAlert(alertId: String) = runAction(alertId, RESOLVED, RESOLVE_FAILED) { repository.resolveAlert(alertId) }

    fun assignStaff(survivorUid: String, staffUid: String) =
        runAction(assignKey(survivorUid), ASSIGNED, ASSIGN_FAILED) { repository.assignStaff(survivorUid, staffUid) }

    /** Assigns the signed-in admin; needs their staff profile, which the server checks too. */
    fun assignMe(survivorUid: String) {
        val uid = adminUid ?: return
        if (uid !in _state.value.dashboard.staff) {
            _state.update { it.copy(dashboard = it.dashboard.copy(message = NO_PROFILE)) }
            return
        }
        assignStaff(survivorUid, uid)
    }

    fun dismissMessage() = _state.update { it.copy(dashboard = it.dashboard.copy(message = null)) }

    private fun runAction(key: String, success: UiText, failure: UiText, action: suspend () -> Boolean) {
        val dashboard = _state.value.dashboard
        if (_state.value.gate != AdminGate.Dashboard || key in dashboard.busyKeys) return
        _state.update { it.copy(dashboard = it.dashboard.copy(busyKeys = it.dashboard.busyKeys + key, message = null)) }
        viewModelScope.launch {
            val ok = action()
            _state.update {
                it.copy(dashboard = it.dashboard.copy(busyKeys = it.dashboard.busyKeys - key, message = if (ok) success else failure))
            }
        }
    }

    private fun block() {
        gateJob?.cancel()
        dataJob?.cancel()
        locationJob?.cancel()
        gateJob = null
        dataJob = null
        locationJob = null
        enrollment = null
        adminUid = null
        _state.value = AdminUiState(gate = AdminGate.Blocked)
    }

    companion object {
        const val CODE_LENGTH = 6
        val CODE_FORMAT: UiText = UiText.Resource(R.string.admin_code_format)
        val CODE_REJECTED: UiText = UiText.Resource(R.string.admin_code_rejected)
        val START_FAILED: UiText = UiText.Resource(R.string.admin_setup_failed)
        val ENROLL_FAILED: UiText = UiText.Resource(R.string.admin_enroll_failed)
        val RESOLVED: UiText = UiText.Resource(R.string.admin_resolved)
        val RESOLVE_FAILED: UiText = UiText.Resource(R.string.admin_resolve_failed)
        val ASSIGNED: UiText = UiText.Resource(R.string.admin_assigned)
        val ASSIGN_FAILED: UiText = UiText.Resource(R.string.admin_assign_failed)
        val NO_PROFILE: UiText = UiText.Resource(R.string.admin_own_profile_missing)

        fun assignKey(survivorUid: String) = "assign:$survivorUid"

        private fun enrollmentMessage(error: AuthError): UiText = when (error) {
            AuthError.InvalidCredentials, AuthError.InvalidEmail -> CODE_REJECTED
            AuthError.Network -> UiText.Resource(R.string.admin_network_error)
            else -> ENROLL_FAILED
        }
    }
}
