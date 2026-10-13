package ca.weeklydeals.app.ui.admin

import ca.weeklydeals.app.data.admin.AlertEntry
import ca.weeklydeals.app.data.admin.FakeAdminMfaRepository
import ca.weeklydeals.app.data.admin.FakeAdminRepository
import ca.weeklydeals.app.data.admin.LiveLocationEntry
import ca.weeklydeals.app.data.admin.StaffProfile
import ca.weeklydeals.app.data.admin.UserStatus
import ca.weeklydeals.app.data.admin.UserStatusEntry
import ca.weeklydeals.app.data.auth.AuthError
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.location.LocationReading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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

@OptIn(ExperimentalCoroutinesApi::class)
class AdminViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeAdminRepository()
    private val mfa = FakeAdminMfaRepository()
    private lateinit var viewModel: AdminViewModel

    private val admin = AuthState.SignedIn(ADMIN_UID, Role.ADMIN)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = AdminViewModel(repository, mfa)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val state get() = viewModel.state.value

    @Test
    fun `non-admin auth states are blocked and never touch the repository or mfa`() = runTest(dispatcher) {
        val states = listOf(
            AuthState.SignedOut,
            AuthState.SignedIn("u1", Role.SURVIVOR),
            AuthState.SignedIn("u2", Role.TRUSTED),
            AuthState.MissingRole("u3"),
            AuthState.RoleUnavailable("u4"),
        )
        for (authState in states) {
            viewModel.onAuthState(authState)
            runCurrent()
            assertEquals(AdminGate.Blocked, state.gate)
        }
        assertTrue(repository.calls.isEmpty())
        assertTrue(mfa.calls.isEmpty())
        assertFalse(AuthState.SignedIn("u1", Role.SURVIVOR).isAdmin())
        assertTrue(admin.isAdmin())
    }

    @Test
    fun `required and not enrolled shows enrollment without loading data`() = runTest(dispatcher) {
        mfa.required = true
        mfa.enrolled = false

        viewModel.onAuthState(admin)
        runCurrent()

        assertEquals(AdminGate.Enrollment, state.gate)
        assertEquals("SECRET", state.enrollment.secretKey)
        assertEquals("otpauth://totp/x", state.enrollment.qrCodeUri)
        assertFalse(state.enrollment.optional)
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `required enrollment asks to sign in again and reads nothing`() = runTest(dispatcher) {
        viewModel.onAuthState(admin)
        runCurrent()

        viewModel.confirmEnrollment("123456")
        runCurrent()

        // This sign-in has no second factor yet, so Security Rules would deny the dashboard.
        assertTrue("finishTotpEnrollment:123456" in mfa.calls)
        assertEquals(AdminGate.Enrollment, state.gate)
        assertTrue(state.enrollment.signInAgain)
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `wrong enrollment code stays on enrollment with a message`() = runTest(dispatcher) {
        mfa.finishResult = FakeAdminMfaRepository.REJECTED
        viewModel.onAuthState(admin)
        runCurrent()

        viewModel.confirmEnrollment("000000")
        runCurrent()

        assertEquals(AdminGate.Enrollment, state.gate)
        assertEquals(AdminViewModel.CODE_REJECTED, state.enrollment.message)
        assertFalse(state.enrollment.busy)
    }

    @Test
    fun `malformed enrollment code is rejected locally`() = runTest(dispatcher) {
        viewModel.onAuthState(admin)
        runCurrent()

        viewModel.confirmEnrollment("12ab")
        runCurrent()

        assertEquals(AdminViewModel.CODE_FORMAT, state.enrollment.message)
        assertTrue(mfa.calls.none { it.startsWith("finishTotpEnrollment") })
    }

    @Test
    fun `enrollment start failure offers retry`() = runTest(dispatcher) {
        mfa.startResult = AuthResult.Failure(AuthError.Network)
        viewModel.onAuthState(admin)
        runCurrent()
        assertTrue(state.enrollment.startFailed)

        mfa.startResult = AuthResult.Success(ca.weeklydeals.app.data.admin.FakeTotpEnrollment("K2"))
        viewModel.retryEnrollment()
        runCurrent()
        assertEquals("K2", state.enrollment.secretKey)
    }

    @Test
    fun `enrolled admin goes straight to the dashboard`() = runTest(dispatcher) {
        mfa.enrolled = true
        viewModel.onAuthState(admin)
        runCurrent()

        assertEquals(AdminGate.Dashboard, state.gate)
        assertFalse(state.dashboard.secondFactorOff)
        assertTrue(mfa.calls.none { it == "startTotpEnrollment" })
    }

    @Test
    fun `not required and not enrolled shows the dashboard with the banner, and set up is optional`() = runTest(dispatcher) {
        mfa.required = false
        viewModel.onAuthState(admin)
        runCurrent()

        assertEquals(AdminGate.Dashboard, state.gate)
        assertTrue(state.dashboard.secondFactorOff)

        viewModel.beginOptionalEnrollment()
        runCurrent()
        assertEquals(AdminGate.Enrollment, state.gate)
        assertTrue(state.enrollment.optional)

        viewModel.skipEnrollment()
        assertEquals(AdminGate.Dashboard, state.gate)
    }

    @Test
    fun `optional enrollment from the banner returns to the dashboard`() = runTest(dispatcher) {
        mfa.required = false
        viewModel.onAuthState(admin)
        runCurrent()

        viewModel.beginOptionalEnrollment()
        runCurrent()
        viewModel.confirmEnrollment("123456")
        runCurrent()

        assertEquals(AdminGate.Dashboard, state.gate)
        assertFalse(state.enrollment.signInAgain)
    }

    @Test
    fun `skip is ignored when enrollment is required`() = runTest(dispatcher) {
        viewModel.onAuthState(admin)
        runCurrent()

        viewModel.skipEnrollment()

        assertEquals(AdminGate.Enrollment, state.gate)
    }

    @Test
    fun `statuses are sorted in danger first then most recently seen`() = runTest(dispatcher) {
        repository.users.value = listOf(
            UserStatusEntry("old", UserStatus.SAFE, 1_000, null, null),
            UserStatusEntry("never", UserStatus.UNKNOWN, null, null, null),
            UserStatusEntry("danger", UserStatus.IN_DANGER, 500, "a1", null),
            UserStatusEntry("recent", UserStatus.SAFE, 9_000, null, null),
        )
        openDashboard()

        assertEquals(listOf("danger", "recent", "old", "never"), state.dashboard.users.map { it.uid })
        assertFalse(state.dashboard.loading)
    }

    @Test
    fun `dashboard updates live when a status changes`() = runTest(dispatcher) {
        repository.users.value = listOf(UserStatusEntry("u1", UserStatus.SAFE, 1_000, null, null))
        openDashboard()

        repository.users.value = listOf(UserStatusEntry("u1", UserStatus.IN_DANGER, 2_000, "a1", null))
        runCurrent()

        assertEquals(UserStatus.IN_DANGER, state.dashboard.users.single().status)
    }

    @Test
    fun `a failed listener shows the load error and retry recovers`() = runTest(dispatcher) {
        repository.failUsers = true
        openDashboard()
        assertTrue(state.dashboard.loadError)

        repository.failUsers = false
        viewModel.retryLoad()
        runCurrent()
        assertFalse(state.dashboard.loadError)
    }

    @Test
    fun `alerts without a fix fall back to the live location`() = runTest(dispatcher) {
        val fix = LocationReading(51.0, -114.0, 5.0, 100)
        val live = LocationReading(52.0, -113.0, 8.0, 200)
        repository.alerts.value = listOf(
            AlertEntry("a1", "u1", "active", fix, createdAt = 10),
            AlertEntry("a2", "u2", "active", null, createdAt = 20),
        )
        repository.liveLocations.value = mapOf("u2" to LiveLocationEntry("u2", live))
        openDashboard()

        val alerts = state.dashboard.alerts
        assertEquals(listOf("a2", "a1"), alerts.map { it.alert.id })
        assertEquals(live, alerts[0].position)
        assertTrue(alerts[0].fromLiveLocation)
        assertEquals(fix, alerts[1].position)
        assertFalse(alerts[1].fromLiveLocation)
    }

    @Test
    fun `resolve calls the repository and reports the result`() = runTest(dispatcher) {
        openDashboard()

        viewModel.resolveAlert("a1")
        assertTrue("a1" in state.dashboard.busyKeys)
        runCurrent()

        assertTrue("resolveAlert:a1" in repository.calls)
        assertEquals(AdminViewModel.RESOLVED, state.dashboard.message)
        assertTrue(state.dashboard.busyKeys.isEmpty())

        repository.actionResult = false
        viewModel.resolveAlert("a1")
        runCurrent()
        assertEquals(AdminViewModel.RESOLVE_FAILED, state.dashboard.message)
    }

    @Test
    fun `assign staff and assign me call the repository`() = runTest(dispatcher) {
        repository.staff.value = mapOf(ADMIN_UID to StaffProfile(ADMIN_UID, "Jordan", "Case worker", "1", "j@example.org"))
        openDashboard()

        viewModel.assignStaff("u1", "s9")
        runCurrent()
        viewModel.assignMe("u2")
        runCurrent()

        assertTrue("assignStaff:u1:s9" in repository.calls)
        assertTrue("assignStaff:u2:$ADMIN_UID" in repository.calls)
        assertEquals(AdminViewModel.ASSIGNED, state.dashboard.message)
    }

    @Test
    fun `assign me without a staff profile explains instead of calling`() = runTest(dispatcher) {
        openDashboard()

        viewModel.assignMe("u1")
        runCurrent()

        assertTrue(repository.calls.none { it.startsWith("assignStaff") })
        assertEquals(AdminViewModel.NO_PROFILE, state.dashboard.message)
    }

    @Test
    fun `selected user location updates live`() = runTest(dispatcher) {
        openDashboard()
        viewModel.selectUser("u1")
        runCurrent()
        assertNull(state.dashboard.selectedLocation)

        val first = LocationReading(51.0, -114.0, 5.0, 1_000)
        repository.liveLocations.value = mapOf("u1" to LiveLocationEntry("u1", first))
        runCurrent()
        assertEquals(first, state.dashboard.selectedLocation?.reading)

        val second = first.copy(latitude = 51.1, recordedAt = 2_000)
        repository.liveLocations.value = mapOf("u1" to LiveLocationEntry("u1", second))
        runCurrent()
        assertEquals(second, state.dashboard.selectedLocation?.reading)

        viewModel.selectUser(null)
        assertNull(state.dashboard.selectedUid)
    }

    @Test
    fun `losing the admin role blocks and resets the dashboard`() = runTest(dispatcher) {
        repository.users.value = listOf(UserStatusEntry("u1", UserStatus.SAFE, 1, null, null))
        openDashboard()

        viewModel.onAuthState(AuthState.SignedOut)
        runCurrent()
        repository.calls.clear()
        repository.users.value = emptyList()
        runCurrent()

        assertEquals(AdminGate.Blocked, state.gate)
        assertTrue(state.dashboard.users.isEmpty())
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `actions are ignored while blocked`() = runTest(dispatcher) {
        viewModel.resolveAlert("a1")
        viewModel.assignStaff("u1", "s1")
        viewModel.selectUser("u1")
        runCurrent()

        assertTrue(repository.calls.isEmpty())
    }

    private fun kotlinx.coroutines.test.TestScope.openDashboard() {
        mfa.enrolled = true
        viewModel.onAuthState(admin)
        runCurrent()
        assertEquals(AdminGate.Dashboard, state.gate)
    }

    private companion object {
        const val ADMIN_UID = "admin-uid"
    }
}
