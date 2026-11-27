package ca.weeklydeals.app.ui.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.location.LocationRepository
import ca.weeklydeals.app.data.location.LocationResult
import ca.weeklydeals.app.data.nearby.NearbyCategory
import ca.weeklydeals.app.data.nearby.NearbyOutcome
import ca.weeklydeals.app.data.nearby.NearbyPlace
import ca.weeklydeals.app.data.nearby.NearbySearch
import ca.weeklydeals.app.data.nearby.NearbyServices
import ca.weeklydeals.app.data.nearby.SearchCenter
import ca.weeklydeals.app.ui.location.LocationPermissionStatus
import ca.weeklydeals.app.ui.text.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NearbyServicesUiState(
    val permission: LocationPermissionStatus = LocationPermissionStatus.NOT_REQUESTED,
    /** Show the in-app explanation (cover wording) before the system dialog. */
    val showRationale: Boolean = false,
    /** One-shot request for the route to launch the system permission dialog. */
    val requestPermission: Boolean = false,
    /** Where the map is centred and the places were searched from; null until known. */
    val center: SearchCenter? = null,
    /** True when [center] is the last saved fix (location denied or unavailable), not a fresh one. */
    val centerIsLastKnown: Boolean = false,
    val loading: Boolean = false,
    /** Nearest first, both kinds; [visiblePlaces] applies the filters. */
    val places: List<NearbyPlace> = emptyList(),
    /** Which source the places came from, for the attribution line. */
    val source: String? = null,
    /** Set while [places] are saved results from an earlier search rather than a fresh one. */
    val savedAt: Long? = null,
    val showHospitals: Boolean = true,
    val showPolice: Boolean = true,
    val showSafePlaces: Boolean = true,
    /** The place picked on the map or in the list. */
    val selectedId: String? = null,
    val message: UiText? = null,
    /** False while locked: there is nothing to search with. */
    val available: Boolean = true,
) {
    val permissionGranted: Boolean
        get() = permission == LocationPermissionStatus.PRECISE || permission == LocationPermissionStatus.APPROXIMATE

    val visiblePlaces: List<NearbyPlace>
        get() = places.filter { isShown(it.category) }

    fun isShown(category: NearbyCategory): Boolean = when (category) {
        NearbyCategory.HOSPITAL -> showHospitals
        NearbyCategory.POLICE -> showPolice
        NearbyCategory.SAFE_PLACE -> showSafePlaces
    }
}

/**
 * State holder for Nearby services (backlog 48.2–48.4): finds the survivor, then nearby
 * hospitals and police, with the last search as the offline fallback. Either dependency may be
 * null (locked); the screen then says so instead of crashing. Coordinates are never logged.
 */
class NearbyServicesViewModel(
    private val location: LocationRepository?,
    private val services: NearbyServices?,
) : ViewModel() {

    private val _state = MutableStateFlow(
        NearbyServicesUiState(
            available = location != null && services != null,
            message = if (location == null || services == null) MSG_NOT_AVAILABLE else null,
        ),
    )
    val state: StateFlow<NearbyServicesUiState> = _state.asStateFlow()

    /** The first permission check decides whether to search or to explain and ask. */
    private var checked = false

    /** Set once any search has answered, so the saved results loaded at start never replace it. */
    private var searched = false

    init {
        // Saved results show at once, so a weak connection still has something to call.
        services?.let { repo ->
            viewModelScope.launch {
                val saved = safely { repo.cached() }
                if (saved != null && !searched) _state.update { it.showSaved(saved) }
            }
        }
    }

    /** The route reports the grant when the screen opens and whenever it resumes. */
    fun onPermissionChecked(granted: Boolean, precise: Boolean) {
        val first = !checked
        checked = true
        val wasGranted = _state.value.permissionGranted
        when {
            granted -> {
                _state.update { it.copy(permission = if (precise) LocationPermissionStatus.PRECISE else LocationPermissionStatus.APPROXIMATE) }
                // First open, or just turned on in Settings.
                if (first || !wasGranted) refresh()
            }
            wasGranted -> _state.update { it.copy(permission = LocationPermissionStatus.NOT_REQUESTED) }
            first && _state.value.available -> _state.update { it.copy(showRationale = true) }
        }
    }

    /** "Allow location": explains first, or points to Settings once the system won't ask again. */
    fun onAllowLocationClicked() {
        if (_state.value.permission == LocationPermissionStatus.PERMANENTLY_DENIED) {
            _state.update { it.copy(message = MSG_OPEN_SETTINGS) }
        } else {
            _state.update { it.copy(showRationale = true) }
        }
    }

    fun onRationaleAccepted() {
        _state.update { it.copy(showRationale = false, requestPermission = true) }
    }

    fun onRationaleDismissed() {
        _state.update { it.copy(showRationale = false) }
        useLastKnown(MSG_DENIED_LAST_KNOWN, MSG_DENIED)
    }

    fun onPermissionRequestLaunched() {
        _state.update { it.copy(requestPermission = false) }
    }

    /** Same reading of `shouldShowRequestPermissionRationale` as Share location (3.1). */
    fun onPermissionResult(granted: Boolean, precise: Boolean, rationaleBefore: Boolean, rationaleAfter: Boolean) {
        if (granted) {
            _state.update { it.copy(permission = if (precise) LocationPermissionStatus.PRECISE else LocationPermissionStatus.APPROXIMATE) }
            refresh()
            return
        }
        val canAskAgain = rationaleAfter ||
            (!rationaleBefore && _state.value.permission != LocationPermissionStatus.DENIED)
        _state.update {
            it.copy(permission = if (canAskAgain) LocationPermissionStatus.DENIED else LocationPermissionStatus.PERMANENTLY_DENIED)
        }
        useLastKnown(MSG_DENIED_LAST_KNOWN, if (canAskAgain) MSG_DENIED else MSG_OPEN_SETTINGS)
    }

    /** Finds the phone, then searches around it. "Search again" calls this too. */
    fun refresh() {
        val repo = location ?: return
        if (_state.value.loading) return
        if (!_state.value.permissionGranted) {
            onAllowLocationClicked()
            return
        }
        _state.update { it.copy(loading = true, message = null) }
        viewModelScope.launch {
            when (val result = safely { repo.refresh() } ?: LocationResult.Unavailable) {
                is LocationResult.Success -> {
                    val center = SearchCenter(result.reading.latitude, result.reading.longitude)
                    _state.update { it.copy(center = center, centerIsLastKnown = false) }
                    search(center)
                }
                LocationResult.PermissionMissing -> {
                    _state.update { it.copy(loading = false, permission = LocationPermissionStatus.NOT_REQUESTED) }
                    useLastKnown(MSG_DENIED_LAST_KNOWN, MSG_DENIED)
                }
                LocationResult.Unavailable -> {
                    _state.update { it.copy(loading = false) }
                    useLastKnown(MSG_UNAVAILABLE_LAST_KNOWN, MSG_UNAVAILABLE)
                }
            }
        }
    }

    /**
     * The fallback when there's no fresh fix: search around the last saved location (from Share
     * location) if there is one, otherwise keep the saved results and say why.
     */
    private fun useLastKnown(withFix: UiText, withoutFix: UiText) {
        val repo = location ?: return
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val reading = safely { repo.lastKnown() }
            if (reading == null) {
                _state.update { it.copy(loading = false, message = withoutFix) }
            } else {
                val center = SearchCenter(reading.latitude, reading.longitude)
                _state.update { it.copy(center = center, centerIsLastKnown = true) }
                search(center, note = withFix)
            }
        }
    }

    private suspend fun search(center: SearchCenter, note: UiText? = null) {
        val repo = services ?: return
        _state.update { it.copy(loading = true) }
        val outcome = safely { repo.search(center) } ?: NearbyOutcome.Failed
        searched = true
        _state.update { current ->
            when (outcome) {
                is NearbyOutcome.Fresh -> current.copy(
                    loading = false,
                    places = outcome.search.places,
                    source = outcome.search.source,
                    savedAt = null,
                    selectedId = current.selectedId?.takeIf { id -> outcome.search.places.any { it.id == id } },
                    message = if (outcome.search.places.isEmpty()) MSG_NONE_FOUND else note,
                )
                is NearbyOutcome.Saved -> current.showSaved(outcome.search).copy(loading = false, message = MSG_OFFLINE)
                NearbyOutcome.Failed -> current.copy(loading = false, message = MSG_FAILED)
            }
        }
    }

    fun onToggleHospitals() = toggle(NearbyCategory.HOSPITAL)

    fun onTogglePolice() = toggle(NearbyCategory.POLICE)

    fun onToggleSafePlaces() = toggle(NearbyCategory.SAFE_PLACE)

    private fun toggle(category: NearbyCategory) {
        _state.update { current ->
            val next = when (category) {
                NearbyCategory.HOSPITAL -> current.copy(showHospitals = !current.showHospitals)
                NearbyCategory.POLICE -> current.copy(showPolice = !current.showPolice)
                NearbyCategory.SAFE_PLACE -> current.copy(showSafePlaces = !current.showSafePlaces)
            }
            // A place hidden by the filter can't stay selected.
            val selected = next.places.firstOrNull { it.id == next.selectedId }
            if (selected != null && !next.isShown(selected.category)) next.copy(selectedId = null) else next
        }
    }

    /** A marker or list item was tapped; tapping the selected one again clears it. */
    fun onPlaceSelected(id: String?) {
        _state.update { it.copy(selectedId = if (id == it.selectedId) null else id) }
    }

    private fun NearbyServicesUiState.showSaved(saved: NearbySearch) = copy(
        places = saved.places,
        source = saved.source,
        savedAt = saved.fetchedAt,
    )

    private suspend fun <T> safely(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // The database closes when the app locks mid-call.
        null
    }

    companion object {
        val MSG_NOT_AVAILABLE = UiText.Resource(R.string.nearby_msg_not_available)
        val MSG_DENIED = UiText.Resource(R.string.nearby_msg_denied)
        val MSG_DENIED_LAST_KNOWN = UiText.Resource(R.string.nearby_msg_denied_last_known)
        val MSG_OPEN_SETTINGS = UiText.Resource(R.string.nearby_msg_open_settings)
        val MSG_UNAVAILABLE = UiText.Resource(R.string.nearby_msg_unavailable)
        val MSG_UNAVAILABLE_LAST_KNOWN = UiText.Resource(R.string.nearby_msg_unavailable_last_known)
        val MSG_OFFLINE = UiText.Resource(R.string.nearby_msg_offline)
        val MSG_FAILED = UiText.Resource(R.string.nearby_msg_failed)
        val MSG_NONE_FOUND = UiText.Resource(R.string.nearby_msg_none_found)
    }
}
