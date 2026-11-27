package ca.weeklydeals.app.ui.nearby

import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.location.LocationRepository
import ca.weeklydeals.app.data.location.LocationResult
import ca.weeklydeals.app.data.nearby.NearbyCategory
import ca.weeklydeals.app.data.nearby.NearbyOutcome
import ca.weeklydeals.app.data.nearby.NearbyPlace
import ca.weeklydeals.app.data.nearby.NearbySearch
import ca.weeklydeals.app.data.nearby.NearbyServices
import ca.weeklydeals.app.data.nearby.SearchCenter
import ca.weeklydeals.app.ui.location.LocationPermissionStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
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
class NearbyServicesViewModelTest {

    private val dispatcher: TestDispatcher = StandardTestDispatcher()
    private val fix = LocationReading(53.5461, -113.4938, 12.0, 1_000L)
    private val oldFix = LocationReading(53.6000, -113.5000, 30.0, 500L)
    private val hospital = NearbyPlace("osm:way/1", NearbyCategory.HOSPITAL, "Test Hospital", "1 Test St", "780-555-0100", 53.547, -113.494)
    private val police = NearbyPlace("osm:node/2", NearbyCategory.POLICE, "Test Police", null, null, 53.548, -113.494)
    private val fresh = NearbySearch(listOf(hospital, police), 2_000L, "OpenStreetMap")
    private val saved = NearbySearch(listOf(police), 900L, "OpenStreetMap")

    private val location = FakeLocation()
    private val services = FakeServices()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(loc: LocationRepository? = location, nearby: NearbyServices? = services) =
        NearbyServicesViewModel(loc, nearby)

    @Test
    fun `saved results show at once, before any location`() = runTest(dispatcher) {
        services.cachedSearch = saved
        val vm = viewModel()
        runCurrent()

        assertEquals(listOf(police), vm.state.value.places)
        assertEquals(900L, vm.state.value.savedAt)
        assertNull(vm.state.value.center)
    }

    @Test
    fun `with permission, opening finds the phone and loads fresh results`() = runTest(dispatcher) {
        services.cachedSearch = saved
        services.outcome = NearbyOutcome.Fresh(fresh)
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)
        runCurrent()

        val state = vm.state.value
        assertEquals(SearchCenter(53.5461, -113.4938), state.center)
        assertFalse(state.centerIsLastKnown)
        assertEquals(listOf(hospital, police), state.places)
        assertNull(state.savedAt)
        assertFalse(state.loading)
        assertNull(state.message)
        assertEquals(listOf(SearchCenter(53.5461, -113.4938)), services.searches)
    }

    @Test
    fun `loading shows while the search runs`() = runTest(dispatcher) {
        val gate = CompletableDeferred<NearbyOutcome>()
        services.pending = gate
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = false)
        runCurrent()

        assertTrue(vm.state.value.loading)
        assertEquals(LocationPermissionStatus.APPROXIMATE, vm.state.value.permission)
        // A second tap while loading doesn't start another search.
        vm.refresh()
        runCurrent()
        assertEquals(1, services.searches.size)

        gate.complete(NearbyOutcome.Fresh(fresh))
        runCurrent()
        assertFalse(vm.state.value.loading)
        assertEquals(2, vm.state.value.places.size)
    }

    @Test
    fun `without permission, opening explains with cover wording before asking`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onPermissionChecked(granted = false, precise = false)
        runCurrent()

        assertTrue(vm.state.value.showRationale)
        assertEquals(0, location.refreshCalls)

        vm.onRationaleAccepted()
        assertTrue(vm.state.value.requestPermission)
        vm.onPermissionRequestLaunched()
        assertFalse(vm.state.value.requestPermission)

        // Resuming later doesn't nag again.
        vm.onRationaleDismissed()
        vm.onPermissionChecked(granted = false, precise = false)
        assertFalse(vm.state.value.showRationale)
    }

    @Test
    fun `denied falls back to the last saved location`() = runTest(dispatcher) {
        location.last = oldFix
        services.outcome = NearbyOutcome.Fresh(fresh)
        val vm = viewModel()
        vm.onPermissionChecked(granted = false, precise = false)
        vm.onRationaleAccepted()
        vm.onPermissionResult(granted = false, precise = false, rationaleBefore = false, rationaleAfter = true)
        runCurrent()

        val state = vm.state.value
        assertEquals(LocationPermissionStatus.DENIED, state.permission)
        assertEquals(SearchCenter(53.6, -113.5), state.center)
        assertTrue(state.centerIsLastKnown)
        assertEquals(listOf(hospital, police), state.places)
        assertEquals(NearbyServicesViewModel.MSG_DENIED_LAST_KNOWN, state.message)
        assertEquals(0, location.refreshCalls)
    }

    @Test
    fun `denied with no saved location keeps the saved results and says why`() = runTest(dispatcher) {
        services.cachedSearch = saved
        val vm = viewModel()
        vm.onPermissionChecked(granted = false, precise = false)
        vm.onRationaleDismissed()
        runCurrent()

        val state = vm.state.value
        assertNull(state.center)
        assertEquals(listOf(police), state.places)
        assertEquals(900L, state.savedAt)
        assertEquals(NearbyServicesViewModel.MSG_DENIED, state.message)
        assertTrue(services.searches.isEmpty())
    }

    @Test
    fun `a second denial the system won't ask again points to Settings`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onPermissionResult(granted = false, precise = false, rationaleBefore = true, rationaleAfter = false)
        runCurrent()

        assertEquals(LocationPermissionStatus.PERMANENTLY_DENIED, vm.state.value.permission)
        assertEquals(NearbyServicesViewModel.MSG_OPEN_SETTINGS, vm.state.value.message)
        vm.onAllowLocationClicked()
        assertFalse(vm.state.value.showRationale)
        assertEquals(NearbyServicesViewModel.MSG_OPEN_SETTINGS, vm.state.value.message)
    }

    @Test
    fun `granting in the dialog searches straight away`() = runTest(dispatcher) {
        services.outcome = NearbyOutcome.Fresh(fresh)
        val vm = viewModel()
        vm.onPermissionResult(granted = true, precise = true, rationaleBefore = false, rationaleAfter = false)
        runCurrent()

        assertEquals(LocationPermissionStatus.PRECISE, vm.state.value.permission)
        assertEquals(1, location.refreshCalls)
        assertEquals(2, vm.state.value.places.size)
    }

    @Test
    fun `turning location on in Settings searches on resume`() = runTest(dispatcher) {
        services.outcome = NearbyOutcome.Fresh(fresh)
        val vm = viewModel()
        vm.onPermissionChecked(granted = false, precise = false)
        vm.onRationaleDismissed()
        runCurrent()
        assertEquals(0, location.refreshCalls)

        vm.onPermissionChecked(granted = true, precise = true)
        runCurrent()
        assertEquals(1, location.refreshCalls)
        assertEquals(2, vm.state.value.places.size)
    }

    @Test
    fun `no connection shows the saved results with their time`() = runTest(dispatcher) {
        services.outcome = NearbyOutcome.Saved(saved)
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)
        runCurrent()

        val state = vm.state.value
        assertEquals(listOf(police), state.places)
        assertEquals(900L, state.savedAt)
        assertEquals(NearbyServicesViewModel.MSG_OFFLINE, state.message)
        assertFalse(state.loading)
    }

    @Test
    fun `no connection and nothing saved says so`() = runTest(dispatcher) {
        services.outcome = NearbyOutcome.Failed
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)
        runCurrent()

        assertEquals(NearbyServicesViewModel.MSG_FAILED, vm.state.value.message)
        assertTrue(vm.state.value.places.isEmpty())
    }

    @Test
    fun `a search that throws is treated as failed`() = runTest(dispatcher) {
        services.throwOnSearch = true
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)
        runCurrent()

        assertEquals(NearbyServicesViewModel.MSG_FAILED, vm.state.value.message)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `no fix right now uses the last saved location`() = runTest(dispatcher) {
        location.result = LocationResult.Unavailable
        location.last = oldFix
        services.outcome = NearbyOutcome.Fresh(fresh)
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)
        runCurrent()

        assertTrue(vm.state.value.centerIsLastKnown)
        assertEquals(NearbyServicesViewModel.MSG_UNAVAILABLE_LAST_KNOWN, vm.state.value.message)
        assertEquals(listOf(SearchCenter(53.6, -113.5)), services.searches)
    }

    @Test
    fun `no fix and no saved location says check location`() = runTest(dispatcher) {
        location.result = LocationResult.Unavailable
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)
        runCurrent()

        assertEquals(NearbyServicesViewModel.MSG_UNAVAILABLE, vm.state.value.message)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `nothing nearby says so`() = runTest(dispatcher) {
        services.outcome = NearbyOutcome.Fresh(NearbySearch(emptyList(), 2_000L, "OpenStreetMap"))
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)
        runCurrent()

        assertEquals(NearbyServicesViewModel.MSG_NONE_FOUND, vm.state.value.message)
    }

    @Test
    fun `filters hide each kind and a hidden selection is cleared`() = runTest(dispatcher) {
        services.outcome = NearbyOutcome.Fresh(fresh)
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)
        runCurrent()
        vm.onPlaceSelected(hospital.id)
        assertEquals(hospital.id, vm.state.value.selectedId)

        vm.onToggleHospitals()
        assertEquals(listOf(police), vm.state.value.visiblePlaces)
        assertNull(vm.state.value.selectedId)

        vm.onTogglePolice()
        assertTrue(vm.state.value.visiblePlaces.isEmpty())
        // The full results are kept, so turning a filter back on needs no new search.
        assertEquals(2, vm.state.value.places.size)

        vm.onToggleHospitals()
        assertEquals(listOf(hospital), vm.state.value.visiblePlaces)
        assertEquals(1, services.searches.size)
    }

    @Test
    fun `selecting the same place again clears it`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onPlaceSelected("a")
        vm.onPlaceSelected("a")
        assertNull(vm.state.value.selectedId)
    }

    @Test
    fun `locked shows a message and never asks for permission`() = runTest(dispatcher) {
        val vm = viewModel(loc = null, nearby = null)
        vm.onPermissionChecked(granted = false, precise = false)
        vm.refresh()
        runCurrent()

        assertFalse(vm.state.value.available)
        assertFalse(vm.state.value.showRationale)
        assertEquals(NearbyServicesViewModel.MSG_NOT_AVAILABLE, vm.state.value.message)
    }

    private inner class FakeLocation : LocationRepository {
        var result: LocationResult = LocationResult.Success(fix)
        var last: LocationReading? = null
        var refreshCalls = 0

        override suspend fun refresh(): LocationResult {
            refreshCalls++
            return result
        }

        override suspend fun lastKnown(): LocationReading? = last

        override fun observeLastKnown(): Flow<LocationReading?> = flowOf(last)
    }

    private class FakeServices : NearbyServices {
        var cachedSearch: NearbySearch? = null
        var outcome: NearbyOutcome = NearbyOutcome.Failed
        var pending: CompletableDeferred<NearbyOutcome>? = null
        var throwOnSearch = false
        val searches = mutableListOf<SearchCenter>()

        override suspend fun cached(): NearbySearch? = cachedSearch

        override suspend fun search(center: SearchCenter): NearbyOutcome {
            searches += center
            if (throwOnSearch) throw IllegalStateException("database closed")
            return pending?.await() ?: outcome
        }
    }

    @Test
    fun `safe places have their own filter`() = runTest(dispatcher) {
        val safe = NearbyPlace("osm:node/3", NearbyCategory.SAFE_PLACE, "Late Pharmacy", null, null, 53.549, -113.494)
        services.outcome = NearbyOutcome.Fresh(NearbySearch(listOf(hospital, police, safe), 2_000L, "OpenStreetMap"))
        val vm = viewModel()
        vm.onPermissionChecked(granted = true, precise = true)
        runCurrent()
        assertEquals(listOf(hospital, police, safe), vm.state.value.visiblePlaces)

        vm.onPlaceSelected(safe.id)
        vm.onToggleSafePlaces()
        assertEquals(listOf(hospital, police), vm.state.value.visiblePlaces)
        // A hidden place can not stay selected.
        assertNull(vm.state.value.selectedId)
        assertFalse(vm.state.value.showSafePlaces)

        vm.onToggleSafePlaces()
        assertEquals(3, vm.state.value.visiblePlaces.size)
    }
}
