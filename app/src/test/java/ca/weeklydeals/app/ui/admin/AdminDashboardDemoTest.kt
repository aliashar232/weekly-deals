package ca.weeklydeals.app.ui.admin

import ca.weeklydeals.app.data.admin.AlertEntry
import ca.weeklydeals.app.data.admin.FakeAdminMfaRepository
import ca.weeklydeals.app.data.admin.FakeAdminRepository
import ca.weeklydeals.app.data.admin.LiveLocationEntry
import ca.weeklydeals.app.data.admin.UserStatus
import ca.weeklydeals.app.data.admin.UserStatusEntry
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import java.time.ZoneOffset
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The sprint-review demos (backlog 3.5 and 35.6) replayed on the admin dashboard logic with the
 * fake repository standing in for the Firestore listeners. The backend half of the same demos is
 * functions/test/functions/demo.test.ts; the manual steps are in docs/demo/.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminDashboardDemoTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeAdminRepository()

    // Same as the emulator demo seed: config/adminSecurity.mfaRequired = false, no TOTP enrolled.
    private val mfa = FakeAdminMfaRepository(required = false, enrolled = false)
    private lateinit var viewModel: AdminViewModel

    private val dashboard get() = viewModel.state.value.dashboard

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = AdminViewModel(repository, mfa)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun openDashboard() {
        viewModel.onAuthState(AuthState.SignedIn(ADMIN_UID, Role.ADMIN))
        dispatcher.scheduler.runCurrent()
        assertEquals(AdminGate.Dashboard, viewModel.state.value.gate)
        assertTrue(dashboard.secondFactorOff)
    }

    @Test
    fun `3_5 the selected user's location and Updated time change when they share again`() = runTest(dispatcher) {
        repository.users.value = listOf(safe(lastSeenAt = T1))
        repository.liveLocations.value = mapOf(SURVIVOR to LiveLocationEntry(SURVIVOR, FIRST_FIX))
        openDashboard()

        // Users tab > survivor row: the detail shows the first fix.
        viewModel.selectUser(SURVIVOR)
        runCurrent()
        assertEquals(SURVIVOR, dashboard.selectedUser?.uid)
        assertEquals(FIRST_FIX, dashboard.selectedLocation?.reading)
        val firstText = AdminFormat.coordinates(FIRST_FIX)
        val firstUpdated = AdminFormat.updated(FIRST_FIX.recordedAt, T1, ZoneOffset.UTC)
        assertEquals(UiText.Resource(R.string.admin_coordinates_accuracy, listOf("53.54610", "-113.49380", 10)), firstText)

        // The survivor moves and taps "Update my location" again; the listener pushes the new doc.
        repository.liveLocations.value = mapOf(SURVIVOR to LiveLocationEntry(SURVIVOR, SECOND_FIX))
        repository.users.value = listOf(safe(lastSeenAt = T2))
        runCurrent()

        val reading = dashboard.selectedLocation?.reading
        assertEquals(SECOND_FIX, reading)
        assertTrue(reading!!.recordedAt > FIRST_FIX.recordedAt)
        assertNotEquals(firstText, AdminFormat.coordinates(reading))
        assertNotEquals(firstUpdated, AdminFormat.updated(reading.recordedAt, T2, ZoneOffset.UTC))
        assertEquals(T2, dashboard.selectedUser?.lastSeenAt)
        assertEquals(UserStatus.SAFE, dashboard.selectedUser?.status)
        // Still one listener per selected user, not a new one per update.
        assertEquals(1, repository.calls.count { it == "observeLiveLocation:$SURVIVOR" })
    }

    @Test
    fun `35_6 a distress alert moves the user from Safe to In danger and resolving moves them back`() = runTest(dispatcher) {
        val other = UserStatusEntry(OTHER, UserStatus.SAFE, T2, null, null)
        repository.users.value = listOf(other, safe(lastSeenAt = T1))
        openDashboard()
        assertEquals(listOf(UiText.Resource(R.string.admin_status_safe), UiText.Resource(R.string.admin_status_safe)), dashboard.users.map { AdminFormat.statusLabel(it.status) })
        assertTrue(dashboard.alerts.isEmpty())

        // The survivor taps "Send emergency alert" > "Send alert".
        repository.users.value = listOf(other, UserStatusEntry(SURVIVOR, UserStatus.IN_DANGER, T2, ALERT_ID, null))
        repository.alerts.value = listOf(AlertEntry(ALERT_ID, SURVIVOR, "active", SECOND_FIX, T2))
        runCurrent()

        // Users tab: the in-danger user is listed first with the "In danger" chip.
        val first = dashboard.users.first()
        assertEquals(SURVIVOR, first.uid)
        assertEquals(UiText.Resource(R.string.admin_status_danger), AdminFormat.statusLabel(first.status))
        assertEquals(ALERT_ID, first.activeAlertId)
        // Active alerts tab: one alert, placed at the alert's own fix.
        val alert = dashboard.alerts.single()
        assertEquals(ALERT_ID, alert.alert.id)
        assertEquals(SECOND_FIX, alert.position)
        assertFalse(alert.fromLiveLocation)

        // Resolve, then the server sets the status back to safe and the alert leaves the query.
        viewModel.resolveAlert(ALERT_ID)
        runCurrent()
        assertTrue("resolveAlert:$ALERT_ID" in repository.calls)
        assertEquals(AdminViewModel.RESOLVED, dashboard.message)
        repository.users.value = listOf(other, safe(lastSeenAt = T2))
        repository.alerts.value = emptyList()
        runCurrent()

        assertEquals(UserStatus.SAFE, dashboard.users.first { it.uid == SURVIVOR }.status)
        assertNull(dashboard.users.first { it.uid == SURVIVOR }.activeAlertId)
        assertTrue(dashboard.alerts.isEmpty())
    }

    @Test
    fun `35_6 an alert sent without a fix falls back to the last shared location`() = runTest(dispatcher) {
        repository.users.value = listOf(UserStatusEntry(SURVIVOR, UserStatus.IN_DANGER, T2, ALERT_ID, null))
        repository.liveLocations.value = mapOf(SURVIVOR to LiveLocationEntry(SURVIVOR, FIRST_FIX))
        repository.alerts.value = listOf(AlertEntry(ALERT_ID, SURVIVOR, "active", null, T2))
        openDashboard()

        val alert = dashboard.alerts.single()
        assertEquals(FIRST_FIX, alert.position)
        assertTrue(alert.fromLiveLocation)
    }

    private fun safe(lastSeenAt: Long) = UserStatusEntry(SURVIVOR, UserStatus.SAFE, lastSeenAt, null, null)

    private companion object {
        const val ADMIN_UID = "admin-uid"
        const val SURVIVOR = "survivor-uid-a1b2"
        const val OTHER = "survivor-uid-c3d4"
        const val ALERT_ID = "alert-1"
        const val T1 = 1_760_000_000_000L
        const val T2 = T1 + 90_000L
        val FIRST_FIX = LocationReading(53.5461, -113.4938, 10.0, T1)
        val SECOND_FIX = LocationReading(53.5232, -113.5263, 8.0, T2)
    }
}
