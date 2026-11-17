package ca.weeklydeals.app.ui.admin

import ca.weeklydeals.app.data.admin.AdminData
import ca.weeklydeals.app.data.admin.AlertEntry
import ca.weeklydeals.app.data.admin.AlertMedical
import ca.weeklydeals.app.data.admin.CaseCounts
import ca.weeklydeals.app.data.admin.CaseTier
import ca.weeklydeals.app.data.admin.FakeAdminMfaRepository
import ca.weeklydeals.app.data.admin.FakeAdminRepository
import ca.weeklydeals.app.data.admin.UserStatus
import ca.weeklydeals.app.data.admin.UserStatusEntry
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.auth.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Backlog #62: cases in urgency order, counts at the top, emergency details on active cases. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminCasePriorityViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeAdminRepository()
    private val mfa = FakeAdminMfaRepository()
    private lateinit var viewModel: AdminViewModel

    private val state get() = viewModel.state.value.dashboard

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = AdminViewModel(repository, mfa, clock = { NOW })
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.openDashboard() {
        mfa.enrolled = true
        viewModel.onAuthState(AuthState.SignedIn("admin-uid", Role.ADMIN))
        runCurrent()
        assertEquals(AdminGate.Dashboard, viewModel.state.value.gate)
    }

    /** The 62.4 demo: one survivor with an active alert, one with a recent alert, one quiet. */
    private fun threeSurvivors() {
        repository.users.value = listOf(
            UserStatusEntry("quiet", UserStatus.SAFE, NOW - HOUR, null, null),
            UserStatusEntry("recent", UserStatus.SAFE, NOW - 3 * DAY, null, null),
            UserStatusEntry("active", UserStatus.IN_DANGER, NOW - 5 * DAY, "a1", null),
        )
        repository.alerts.value = listOf(AlertEntry("a1", "active", "active", null, NOW - 2 * MINUTE))
        repository.recentAlerts.value = listOf(
            AlertEntry("a1", "active", "active", null, NOW - 2 * MINUTE),
            AlertEntry("r1", "recent", "resolved", null, NOW - 2 * DAY),
        )
        repository.medical.value = mapOf("a1" to AlertMedical(allergies = "Penicillin", medications = "Inhaler"))
    }

    @Test
    fun `cases are listed active alert first, then recent alert, then quiet`() = runTest(dispatcher) {
        threeSurvivors()
        openDashboard()

        assertEquals(listOf("active", "recent", "quiet"), state.users.map { it.uid })
        assertEquals(CaseTier.ACTIVE_ALERT, state.tierOf("active"))
        assertEquals(CaseTier.RECENT_ALERT, state.tierOf("recent"))
        assertEquals(CaseTier.QUIET, state.tierOf("quiet"))
    }

    @Test
    fun `recent alerts are read from seven days back`() = runTest(dispatcher) {
        openDashboard()

        assertEquals(NOW - AdminData.RECENT_WINDOW_MS, repository.recentSince)
        assertTrue("observeRecentAlerts" in repository.calls)
    }

    @Test
    fun `counts show open alerts, users in danger and users active this week`() = runTest(dispatcher) {
        threeSurvivors()
        repository.users.value = repository.users.value + UserStatusEntry("idle", UserStatus.SAFE, NOW - 40 * DAY, null, null)
        openDashboard()

        assertEquals(CaseCounts(openAlerts = 1, inDanger = 1, activeThisWeek = 3, totalUsers = 4), state.counts)
    }

    @Test
    fun `the active case carries its medical details`() = runTest(dispatcher) {
        threeSurvivors()
        openDashboard()

        val model = state.activeAlertFor("active")
        assertEquals(AlertMedical(allergies = "Penicillin", medications = "Inhaler"), model?.medical)
        assertNull(state.activeAlertFor("recent"))
    }

    @Test
    fun `medical details are read only for active alerts`() = runTest(dispatcher) {
        threeSurvivors()
        openDashboard()

        assertEquals(listOf("observeAlertMedical:a1"), repository.calls.filter { it.startsWith("observeAlertMedical") })
    }

    @Test
    fun `resolving the alert drops its medical details and moves the case to recent`() = runTest(dispatcher) {
        threeSurvivors()
        openDashboard()

        repository.users.value = repository.users.value.map {
            if (it.uid == "active") it.copy(status = UserStatus.SAFE, activeAlertId = null) else it
        }
        repository.alerts.value = emptyList()
        runCurrent()

        assertNull(state.activeAlertFor("active"))
        assertTrue(state.alerts.none { it.medical != null })
        assertEquals(CaseTier.RECENT_ALERT, state.tierOf("active"))
        assertEquals(0, state.counts.openAlerts)
    }

    @Test
    fun `medical details appear and disappear live while the alert is open`() = runTest(dispatcher) {
        threeSurvivors()
        repository.medical.value = emptyMap()
        openDashboard()
        assertNull(state.activeAlertFor("active")?.medical)

        repository.medical.value = mapOf("a1" to AlertMedical(conditions = "Asthma"))
        runCurrent()
        assertEquals("Asthma", state.activeAlertFor("active")?.medical?.conditions)

        repository.medical.value = emptyMap()
        runCurrent()
        assertNull(state.activeAlertFor("active")?.medical)
    }

    @Test
    fun `a failed recent-alerts read still loads the dashboard without the recent tier`() = runTest(dispatcher) {
        threeSurvivors()
        repository.failRecent = true
        openDashboard()

        assertFalse(state.loadError)
        assertFalse(state.loading)
        assertEquals(CaseTier.ACTIVE_ALERT, state.tierOf("active"))
        assertEquals(CaseTier.QUIET, state.tierOf("recent"))
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}
