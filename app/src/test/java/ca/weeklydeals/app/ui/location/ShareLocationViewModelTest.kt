package ca.weeklydeals.app.ui.location

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import ca.weeklydeals.app.data.location.SosOutcome
import ca.weeklydeals.app.data.location.SosQueue
import ca.weeklydeals.app.data.location.AlertCanceller
import ca.weeklydeals.app.data.location.OpenAlert
import ca.weeklydeals.app.data.location.LiveLocationPublisher
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.location.LocationRepository
import ca.weeklydeals.app.data.location.LocationResult
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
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
class ShareLocationViewModelTest {

    private val dispatcher: TestDispatcher = StandardTestDispatcher()
    private val reading = LocationReading(53.5461, -113.4938, 12.0, 1_000L)
    private val repository = FakeLocationRepository()
    private val publisher = FakePublisher()
    private val sender = FakeSosQueue()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        repo: LocationRepository? = repository,
        live: LiveLocationPublisher? = publisher,
        alerts: SosQueue? = sender,
        cancel: AlertCanceller? = null,
    ): ShareLocationViewModel {
        var n = 0
        return ShareLocationViewModel(repo, live, alerts, { "alert-${++n}" }, cancel)
    }

    @Test
    fun `first tap without permission shows the cover-wording rationale, not a refresh`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onUpdateClicked()
        runCurrent()

        assertTrue(vm.state.value.showRationale)
        assertEquals(0, repository.refreshCalls)

        vm.onRationaleAccepted()
        assertFalse(vm.state.value.showRationale)
        assertTrue(vm.state.value.requestPermission)
        vm.onPermissionRequestLaunched()
        assertFalse(vm.state.value.requestPermission)
    }

    @Test
    fun `rationale text uses only cover wording`() {
        assertEquals(UiText.Resource(R.string.hidden_find_deals_near_you_96ef), LOCATION_RATIONALE_TITLE)
        assertEquals(UiText.Resource(R.string.hidden_weekly_deals_uses_your_location_to_find_2eee), LOCATION_RATIONALE_TEXT)
    }

    @Test
    fun `granting precise permission refreshes and publishes`() = runTest(dispatcher) {
        repository.result = LocationResult.Success(reading)
        val vm = viewModel()

        vm.onPermissionResult(granted = true, precise = true, rationaleBefore = false, rationaleAfter = false)
        runCurrent()

        val state = vm.state.value
        assertEquals(LocationPermissionStatus.PRECISE, state.permission)
        assertEquals(1, repository.refreshCalls)
        assertEquals(listOf(reading), publisher.published)
        assertEquals(reading, state.lastKnown)
        assertEquals(ShareLocationViewModel.MSG_SHARED, state.message)
        assertFalse(state.busy)
    }

    @Test
    fun `approximate-only grant is recorded as approximate`() = runTest(dispatcher) {
        repository.result = LocationResult.Success(reading)
        val vm = viewModel()

        vm.onPermissionResult(granted = true, precise = false, rationaleBefore = false, rationaleAfter = false)
        runCurrent()

        assertEquals(LocationPermissionStatus.APPROXIMATE, vm.state.value.permission)
        assertEquals(1, repository.refreshCalls)
    }

    @Test
    fun `publish failure says the location is saved but not shared`() = runTest(dispatcher) {
        repository.result = LocationResult.Success(reading)
        publisher.result = false
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)

        vm.onUpdateClicked()
        runCurrent()

        assertEquals(ShareLocationViewModel.MSG_SAVED_NOT_SHARED, vm.state.value.message)
    }

    @Test
    fun `publish exception is treated as a failure`() = runTest(dispatcher) {
        repository.result = LocationResult.Success(reading)
        publisher.error = IllegalStateException("offline")
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)

        vm.onUpdateClicked()
        runCurrent()

        assertEquals(ShareLocationViewModel.MSG_SAVED_NOT_SHARED, vm.state.value.message)
    }

    @Test
    fun `without a publisher a refresh is only saved locally`() = runTest(dispatcher) {
        repository.result = LocationResult.Success(reading)
        val vm = viewModel(live = null)
        vm.onPermissionChecked(granted = true, precise = true)

        vm.onUpdateClicked()
        runCurrent()

        assertFalse(vm.state.value.canShare)
        assertEquals(ShareLocationViewModel.MSG_SAVED, vm.state.value.message)
    }

    @Test
    fun `first denial can be asked again`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onPermissionResult(granted = false, precise = false, rationaleBefore = false, rationaleAfter = true)

        assertEquals(LocationPermissionStatus.DENIED, vm.state.value.permission)
        assertEquals(ShareLocationViewModel.MSG_DENIED, vm.state.value.message)
        vm.onUpdateClicked()
        assertTrue(vm.state.value.showRationale)
    }

    @Test
    fun `dismissing the very first dialog is not a permanent denial`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onPermissionResult(granted = false, precise = false, rationaleBefore = false, rationaleAfter = false)

        assertEquals(LocationPermissionStatus.DENIED, vm.state.value.permission)
    }

    @Test
    fun `second denial without rationale is permanent and offers settings`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onPermissionResult(granted = false, precise = false, rationaleBefore = true, rationaleAfter = false)

        assertEquals(LocationPermissionStatus.PERMANENTLY_DENIED, vm.state.value.permission)
        assertEquals(ShareLocationViewModel.MSG_OPEN_SETTINGS, vm.state.value.message)
        vm.onUpdateClicked()
        assertFalse(vm.state.value.showRationale)
        assertEquals(0, repository.refreshCalls)
    }

    @Test
    fun `system refusing again after a denial is permanent`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onPermissionResult(granted = false, precise = false, rationaleBefore = false, rationaleAfter = false)

        vm.onPermissionResult(granted = false, precise = false, rationaleBefore = false, rationaleAfter = false)

        assertEquals(LocationPermissionStatus.PERMANENTLY_DENIED, vm.state.value.permission)
    }

    @Test
    fun `granting in settings is picked up on resume`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onPermissionResult(granted = false, precise = false, rationaleBefore = true, rationaleAfter = false)

        vm.onPermissionChecked(granted = true, precise = false)

        assertEquals(LocationPermissionStatus.APPROXIMATE, vm.state.value.permission)
    }

    @Test
    fun `unavailable location shows a message and does not publish`() = runTest(dispatcher) {
        repository.result = LocationResult.Unavailable
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)

        vm.onUpdateClicked()
        runCurrent()

        assertEquals(ShareLocationViewModel.MSG_UNAVAILABLE, vm.state.value.message)
        assertTrue(publisher.published.isEmpty())
    }

    @Test
    fun `permission missing from the repository resets the permission state`() = runTest(dispatcher) {
        repository.result = LocationResult.PermissionMissing
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)

        vm.onUpdateClicked()
        runCurrent()

        assertEquals(LocationPermissionStatus.NOT_REQUESTED, vm.state.value.permission)
        assertEquals(ShareLocationViewModel.MSG_PERMISSION_NEEDED, vm.state.value.message)
    }

    @Test
    fun `null repository degrades to a message`() = runTest(dispatcher) {
        val vm = viewModel(repo = null, live = null, alerts = null)
        vm.onPermissionChecked(granted = true, precise = true)

        vm.onUpdateClicked()
        runCurrent()

        assertEquals(ShareLocationViewModel.MSG_NOT_AVAILABLE, vm.state.value.message)
        assertFalse(vm.state.value.canShare)
        assertFalse(vm.state.value.canSendAlert)
        vm.onSendAlertClicked()
        assertFalse(vm.state.value.showAlertConfirm)
    }

    @Test
    fun `observes the cached location`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        assertNull(vm.state.value.lastKnown)

        repository.cached.value = reading
        runCurrent()

        assertEquals(reading, vm.state.value.lastKnown)
    }

    @Test
    fun `stop sharing reports success and failure`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.stopSharing()
        runCurrent()
        assertEquals(ShareLocationViewModel.MSG_STOPPED, vm.state.value.message)
        assertEquals(1, publisher.stopCalls)

        publisher.stopResult = false
        vm.stopSharing()
        runCurrent()
        assertEquals(ShareLocationViewModel.MSG_STOP_FAILED, vm.state.value.message)
    }

    @Test
    fun `emergency alert needs confirmation and sends the last known location`() = runTest(dispatcher) {
        repository.cached.value = reading
        val vm = viewModel()

        vm.onSendAlertClicked()
        assertTrue(vm.state.value.showAlertConfirm)
        assertTrue(sender.sent.isEmpty())

        vm.onAlertConfirmed()
        runCurrent()

        assertFalse(vm.state.value.showAlertConfirm)
        assertEquals(listOf("alert-1" to reading), sender.sent)
        assertEquals(ShareLocationViewModel.MSG_ALERT_SENT, vm.state.value.message)
    }

    @Test
    fun `cancelling the confirm dialog sends nothing`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onSendAlertClicked()
        vm.onAlertDismissed()
        runCurrent()

        assertFalse(vm.state.value.showAlertConfirm)
        assertTrue(sender.sent.isEmpty())
    }

    @Test
    fun `an alert that could not be queued is retried with the same id`() = runTest(dispatcher) {
        sender.queued = false
        val vm = viewModel()

        vm.onAlertConfirmed()
        runCurrent()
        assertEquals(ShareLocationViewModel.MSG_ALERT_FAILED, vm.state.value.message)

        sender.queued = true
        vm.onAlertConfirmed()
        runCurrent()
        assertEquals(listOf("alert-1", "alert-1"), sender.sent.map { it.first })
        assertEquals(ShareLocationViewModel.MSG_ALERT_SENT, vm.state.value.message)

        vm.onAlertConfirmed()
        runCurrent()
        assertEquals("alert-2", sender.sent.last().first)
    }

    @Test
    fun `offline the alert stays queued and tapping again re-sends the same alert`() = runTest(dispatcher) {
        sender.outcome = SosOutcome.Queued
        val vm = viewModel()

        vm.onAlertConfirmed()
        runCurrent()
        assertEquals(ShareLocationViewModel.MSG_ALERT_QUEUED, vm.state.value.message)
        assertEquals(listOf("alert-1" to ShareLocationViewModel.ALERT_WAIT_MS), sender.awaited)

        sender.outcome = SosOutcome.Delivered
        vm.onAlertConfirmed()
        runCurrent()
        assertEquals(listOf("alert-1", "alert-1"), sender.sent.map { it.first })
        assertEquals(ShareLocationViewModel.MSG_ALERT_SENT, vm.state.value.message)
    }

    @Test
    fun `without a cell network the survivor is told it went via simulated satellite`() = runTest(dispatcher) {
        sender.satellite = true
        val vm = viewModel()

        vm.onAlertConfirmed()
        runCurrent()
        assertEquals(ShareLocationViewModel.MSG_ALERT_SENT_SATELLITE, vm.state.value.message)

        sender.outcome = SosOutcome.Queued
        vm.onAlertConfirmed()
        runCurrent()
        assertEquals(ShareLocationViewModel.MSG_ALERT_QUEUED_SATELLITE, vm.state.value.message)

        sender.outcome = SosOutcome.Refused
        vm.onAlertConfirmed()
        runCurrent()
        assertEquals(ShareLocationViewModel.MSG_ALERT_REFUSED, vm.state.value.message)
    }

    @Test
    fun `the satellite messages say simulated`() {
        assertEquals(UiText.Resource(R.string.hidden_emergency_alert_sent_via_simulated_satellite_5a1c),
            ShareLocationViewModel.MSG_ALERT_SENT_SATELLITE)
        assertEquals(UiText.Resource(R.string.hidden_no_cell_network_alert_waiting_for_simulated_satellite_8e2d),
            ShareLocationViewModel.MSG_ALERT_QUEUED_SATELLITE)
    }

    @Test
    fun `a refused alert says so, is forgotten, and the next tap is a new alert`() = runTest(dispatcher) {
        sender.outcome = SosOutcome.Refused
        val vm = viewModel()
        runCurrent()

        vm.onAlertConfirmed()
        runCurrent()
        assertEquals(ShareLocationViewModel.MSG_ALERT_REFUSED, vm.state.value.message)
        assertEquals(2, sender.takeRefusedCalls)

        sender.outcome = SosOutcome.Delivered
        vm.onAlertConfirmed()
        runCurrent()
        assertEquals("alert-2", sender.sent.last().first)
    }

    @Test
    fun `an alert refused while locked is reported when the screen opens`() = runTest(dispatcher) {
        sender.refused = 1
        val vm = viewModel()
        runCurrent()

        assertEquals(ShareLocationViewModel.MSG_ALERT_REFUSED, vm.state.value.message)
    }

    @Test
    fun `updated time and accuracy are formatted for display`() {
        val zone = ZoneId.of("America/Edmonton")
        val at = LocalDateTime.of(2026, 10, 12, 15, 42).atZone(zone).toInstant().toEpochMilli()
        val sameDay = LocalDateTime.of(2026, 10, 12, 18, 0).atZone(zone).toInstant().toEpochMilli()
        val nextDay = LocalDateTime.of(2026, 10, 13, 9, 0).atZone(zone).toInstant().toEpochMilli()

        // Newer CLDR data puts a narrow no-break space before "PM".
        val todayText = formatUpdated(at, sameDay, zone, Locale.US) as UiText.Resource
        assertEquals(R.string.hidden_location_updated, todayText.id)
        assertEquals("3:42 PM", (todayText.args.single() as String).replace(' ', ' '))
        val earlierText = formatUpdated(at, nextDay, zone, Locale.US) as UiText.Resource
        assertEquals(R.string.hidden_location_updated, earlierText.id)
        assertTrue((earlierText.args.single() as String).startsWith("Oct 12, 2026"))
        assertEquals(UiText.Resource(R.string.hidden_location_accuracy, listOf(12)), formatAccuracy(12.4))
        assertNull(formatAccuracy(0.0))
    }

    @Test
    fun `open alerts are listed and one can be cancelled as a false alarm after confirming`() = runTest(dispatcher) {
        val canceller = FakeCanceller(mutableListOf(OpenAlert("a1", 2_000L), OpenAlert("a2", 1_000L)))
        val vm = viewModel(cancel = canceller)
        runCurrent()
        assertEquals(listOf("a1", "a2"), vm.state.value.openAlerts.map { it.id })

        vm.onCancelAlertClicked("a1")
        assertEquals("a1", vm.state.value.cancelConfirmId)
        assertTrue(canceller.cancelled.isEmpty())

        vm.onCancelAlertConfirmed()
        runCurrent()

        assertEquals(listOf("a1"), canceller.cancelled)
        assertEquals(listOf("a2"), vm.state.value.openAlerts.map { it.id })
        assertEquals(ShareLocationViewModel.MSG_ALERT_CANCELLED, vm.state.value.message)
        assertNull(vm.state.value.cancelConfirmId)
        assertFalse(vm.state.value.cancelling)
    }

    @Test
    fun `dismissing the confirmation cancels nothing`() = runTest(dispatcher) {
        val canceller = FakeCanceller(mutableListOf(OpenAlert("a1", 1L)))
        val vm = viewModel(cancel = canceller)
        runCurrent()

        vm.onCancelAlertClicked("a1")
        vm.onCancelAlertDismissed()
        vm.onCancelAlertConfirmed()
        runCurrent()

        assertTrue(canceller.cancelled.isEmpty())
        assertEquals(listOf("a1"), vm.state.value.openAlerts.map { it.id })
    }

    @Test
    fun `a failed cancellation keeps the alert and says so`() = runTest(dispatcher) {
        val canceller = FakeCanceller(mutableListOf(OpenAlert("a1", 1L))).apply { result = false }
        val vm = viewModel(cancel = canceller)
        runCurrent()

        vm.onCancelAlertClicked("a1")
        vm.onCancelAlertConfirmed()
        runCurrent()

        assertEquals(listOf("a1"), vm.state.value.openAlerts.map { it.id })
        assertEquals(ShareLocationViewModel.MSG_CANCEL_FAILED, vm.state.value.message)
    }

    @Test
    fun `a delivered alert appears in the open alerts`() = runTest(dispatcher) {
        val canceller = FakeCanceller(mutableListOf())
        val vm = viewModel(cancel = canceller)
        runCurrent()
        canceller.open += OpenAlert("alert-1", 5L)

        vm.onSendAlertClicked()
        vm.onAlertConfirmed()
        runCurrent()

        assertEquals(listOf("alert-1"), vm.state.value.openAlerts.map { it.id })
    }

    @Test
    fun `when the open alerts can't be read nothing breaks`() = runTest(dispatcher) {
        val canceller = FakeCanceller(mutableListOf(OpenAlert("a1", 1L))).apply { readError = true }
        val vm = viewModel(cancel = canceller)
        runCurrent()
        assertTrue(vm.state.value.openAlerts.isEmpty())
        vm.onCancelAlertConfirmed() // nothing pending: a no-op
        runCurrent()
        assertTrue(canceller.cancelled.isEmpty())
    }

    private class FakeCanceller(val open: MutableList<OpenAlert>) : AlertCanceller {
        var result = true
        var readError = false
        val cancelled = mutableListOf<String>()

        override suspend fun openAlerts(): List<OpenAlert> {
            if (readError) error("offline")
            return open.toList()
        }

        override suspend fun cancel(alertId: String): Boolean {
            cancelled += alertId
            if (result) open.removeAll { it.id == alertId }
            return result
        }
    }

    private class FakeLocationRepository : LocationRepository {
        var result: LocationResult = LocationResult.Unavailable
        var refreshCalls = 0
        val cached = MutableStateFlow<LocationReading?>(null)

        override suspend fun refresh(): LocationResult {
            refreshCalls++
            (result as? LocationResult.Success)?.let { cached.value = it.reading }
            return result
        }

        override suspend fun lastKnown(): LocationReading? = cached.value

        override fun observeLastKnown(): Flow<LocationReading?> = cached
    }

    private class FakePublisher : LiveLocationPublisher {
        var result = true
        var error: Exception? = null
        var stopResult = true
        var stopCalls = 0
        val published = mutableListOf<LocationReading>()

        override suspend fun publish(reading: LocationReading): Boolean {
            error?.let { throw it }
            published += reading
            return result
        }

        override suspend fun stopSharing(): Boolean {
            stopCalls++
            return stopResult
        }
    }

    private class FakeSosQueue : SosQueue {
        var queued = true
        var outcome = SosOutcome.Delivered
        var refused = 0
        var takeRefusedCalls = 0
        val sent = mutableListOf<Pair<String, LocationReading?>>()
        val awaited = mutableListOf<Pair<String, Long>>()

        override suspend fun queue(clientAlertId: String, reading: LocationReading?): Boolean {
            sent += clientAlertId to reading
            return queued
        }

        override suspend fun awaitOutcome(clientAlertId: String, timeoutMillis: Long): SosOutcome {
            awaited += clientAlertId to timeoutMillis
            return outcome
        }

        override suspend fun takeRefused(): Int {
            takeRefusedCalls++
            return refused.also { refused = 0 }
        }

        var satellite = false

        override suspend fun viaSatellite(clientAlertId: String): Boolean = satellite
    }
}
