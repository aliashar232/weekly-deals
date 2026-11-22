package ca.weeklydeals.app.ui.location

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.location.AlertCanceller
import ca.weeklydeals.app.data.location.OpenAlert
import ca.weeklydeals.app.data.location.SosOutcome
import ca.weeklydeals.app.data.location.SosQueue
import ca.weeklydeals.app.data.location.LiveLocationPublisher
import ca.weeklydeals.app.data.location.LocationAudience
import ca.weeklydeals.app.data.location.LocationSharingControl
import ca.weeklydeals.app.data.location.LocationViewer
import ca.weeklydeals.app.data.location.LocationViewerSource
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.location.LocationRepository
import ca.weeklydeals.app.data.location.LocationResult
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where the location permission stands, as far as the screen needs to know. */
enum class LocationPermissionStatus {
    /** Not granted, and the system dialog can still be shown. */
    NOT_REQUESTED,

    /** Granted, but only approximate location. */
    APPROXIMATE,

    /** Precise location granted. */
    PRECISE,

    /** The user said no; the system will still show the dialog again. */
    DENIED,

    /** The user said no and the system won't ask again; only Settings can grant it. */
    PERMANENTLY_DENIED,
}

data class ShareLocationUiState(
    val lastKnown: LocationReading? = null,
    val permission: LocationPermissionStatus = LocationPermissionStatus.NOT_REQUESTED,
    /** Show the in-app explanation (cover wording) before the system dialog. */
    val showRationale: Boolean = false,
    /** One-shot request for the route to launch the system permission dialog. */
    val requestPermission: Boolean = false,
    val busy: Boolean = false,
    val message: UiText? = null,
    val canShare: Boolean = false,
    val canSendAlert: Boolean = false,
    val showAlertConfirm: Boolean = false,
    /** Wall-clock deadline for the visible, cancellable pre-send countdown. */
    val alertCountdownEndsAtMillis: Long? = null,
    val alertSending: Boolean = false,
    /** The survivor's alerts that are still open, which they can cancel as a false alarm (15.2). */
    val openAlerts: List<OpenAlert> = emptyList(),
    /** The alert whose cancellation is waiting for confirmation, if any. */
    val cancelConfirmId: String? = null,
    val cancelling: Boolean = false,
    /** Background sharing can be turned on here (#57). */
    val canControlSharing: Boolean = false,
    /** True while background sharing runs (57.3). */
    val sharingOn: Boolean = false,
    /** Who sees the shared location (57.1); nobody by default. */
    val audience: LocationAudience = LocationAudience(),
    /** The paired trusted people who can be chosen. */
    val viewers: List<LocationViewer> = emptyList(),
    val viewersLoading: Boolean = false,
    val viewersFailed: Boolean = false,
) {
    val permissionGranted: Boolean
        get() = permission == LocationPermissionStatus.PRECISE || permission == LocationPermissionStatus.APPROXIMATE
}

/**
 * State holder for the hidden app's UiText.Resource(R.string.hidden_share_location_4c2b) screen (backlog 3.1-3.4).
 *
 * Any of the dependencies may be null (locked, or no Firebase); every action then degrades to a
 * message instead of crashing. Coordinates are never logged.
 */
class ShareLocationViewModel(
    private val repository: LocationRepository?,
    private val publisher: LiveLocationPublisher?,
    private val alerts: SosQueue?,
    private val newAlertId: () -> String = { UUID.randomUUID().toString() },
    private val canceller: AlertCanceller? = null,
    private val viewerSource: LocationViewerSource? = null,
    private val sharingControl: LocationSharingControl? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(
        ShareLocationUiState(
            canShare = publisher != null,
            canSendAlert = alerts != null,
            canControlSharing = publisher != null && sharingControl != null,
        ),
    )

    /** "Share my location" was tapped before the permission was granted; start once it is. */
    private var startAfterPermission = false
    val state: StateFlow<ShareLocationUiState> = _state.asStateFlow()

    /**
     * Reused until the alert is delivered or refused, so tapping again while it waits in the
     * outbox re-sends the same alert at once instead of creating a second one.
     */
    private var pendingAlertId: String? = null
    private var alertCountdownJob: Job? = null

    init {
        loadOpenAlerts()
        // An alert the server refused while the app was locked is reported here (design doc 3.3.4).
        alerts?.let { queue ->
            viewModelScope.launch {
                val refused = try {
                    queue.takeRefused()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    0
                }
                if (refused > 0) _state.update { it.copy(message = MSG_ALERT_REFUSED) }
            }
        }
        sharingControl?.let { control ->
            viewModelScope.launch {
                val saved = try {
                    control.audience()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    LocationAudience()
                }
                _state.update { it.copy(audience = saved) }
            }
            viewModelScope.launch {
                control.sharing.collect { on -> _state.update { it.copy(sharingOn = on) } }
            }
        }
        loadViewers()
        repository?.let { repo ->
            viewModelScope.launch {
                repo.observeLastKnown()
                    // The database closes when the app locks; just stop observing.
                    .catch { }
                    .collect { reading -> _state.update { it.copy(lastKnown = reading) } }
            }
        }
    }

    /** The route reports the current grant on start and whenever the screen resumes. */
    fun onPermissionChecked(granted: Boolean, precise: Boolean) {
        _state.update {
            when {
                granted -> it.copy(
                    permission = if (precise) LocationPermissionStatus.PRECISE else LocationPermissionStatus.APPROXIMATE,
                )
                // Revoked in Settings while we were away.
                it.permissionGranted -> it.copy(permission = LocationPermissionStatus.NOT_REQUESTED)
                else -> it
            }
        }
    }

    /** UiText.Resource(R.string.hidden_update_my_location_6b21): explains and asks for permission the first time, otherwise reads a fix. */
    fun onUpdateClicked() {
        val current = _state.value
        when {
            current.busy -> Unit
            current.permissionGranted -> refresh()
            current.permission == LocationPermissionStatus.PERMANENTLY_DENIED ->
                _state.update { it.copy(message = MSG_OPEN_SETTINGS) }
            else -> _state.update { it.copy(showRationale = true, message = null) }
        }
    }

    fun onRationaleAccepted() {
        _state.update { it.copy(showRationale = false, requestPermission = true) }
    }

    fun onRationaleDismissed() {
        _state.update { it.copy(showRationale = false) }
    }

    /** The route launched the system dialog; clears the one-shot request. */
    fun onPermissionRequestLaunched() {
        _state.update { it.copy(requestPermission = false) }
    }

    /**
     * Result of the system dialog. [rationaleBefore] / [rationaleAfter] are
     * `shouldShowRequestPermissionRationale` just before launching and after the result.
     *
     * After a denial, `false` usually means "don't ask again", but it is also false when the user
     * merely dismissed the very first dialog. So the denial only counts as permanent when the
     * system had already wanted a rationale (the user said no before), or when we already saw a
     * denial in this session and the system still refused to ask.
     */
    fun onPermissionResult(granted: Boolean, precise: Boolean, rationaleBefore: Boolean, rationaleAfter: Boolean) {
        if (granted) {
            onPermissionChecked(granted = true, precise = precise)
            refresh()
            if (startAfterPermission) {
                startAfterPermission = false
                startSharing()
            }
        } else {
            startAfterPermission = false
            _state.update {
                val canAskAgain = rationaleAfter ||
                    (!rationaleBefore && it.permission != LocationPermissionStatus.DENIED)
                it.copy(
                    permission = if (canAskAgain) {
                        LocationPermissionStatus.DENIED
                    } else {
                        LocationPermissionStatus.PERMANENTLY_DENIED
                    },
                    message = if (canAskAgain) MSG_DENIED else MSG_OPEN_SETTINGS,
                )
            }
        }
    }

    fun refresh() {
        val repo = repository
        if (repo == null) {
            _state.update { it.copy(message = MSG_NOT_AVAILABLE) }
            return
        }
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val message = try {
                when (val result = repo.refresh()) {
                    is LocationResult.Success -> {
                        _state.update { it.copy(lastKnown = result.reading) }
                        publish(result.reading)
                    }
                    LocationResult.PermissionMissing -> {
                        _state.update { it.copy(permission = LocationPermissionStatus.NOT_REQUESTED) }
                        MSG_PERMISSION_NEEDED
                    }
                    LocationResult.Unavailable -> MSG_UNAVAILABLE
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MSG_UNAVAILABLE
            }
            _state.update { it.copy(busy = false, message = message) }
        }
    }

    // Shared only with the people the survivor chose (#57); with nobody chosen it stays on the phone.
    private suspend fun publish(reading: LocationReading): UiText {
        val live = publisher ?: return MSG_SAVED
        val audience = _state.value.audience
        if (audience.isEmpty) return MSG_SAVED_CHOOSE_PEOPLE
        val shared = try {
            live.publish(reading, audience)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        return if (shared) MSG_SHARED else MSG_SAVED_NOT_SHARED
    }

    /** Loads the paired trusted people who can be chosen (57.1). */
    fun loadViewers() {
        val source = viewerSource ?: return
        _state.update { it.copy(viewersLoading = true, viewersFailed = false) }
        viewModelScope.launch {
            val viewers = try {
                source.viewers()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            _state.update {
                it.copy(viewersLoading = false, viewersFailed = viewers == null, viewers = viewers ?: it.viewers)
            }
        }
    }

    fun onViewerToggled(uid: String) {
        val current = _state.value.audience
        val trusted = if (uid in current.trustedUids) current.trustedUids - uid else current.trustedUids + uid
        applyAudience(current.copy(trustedUids = trusted))
    }

    fun onAdminsToggled() {
        val current = _state.value.audience
        applyAudience(current.copy(admins = !current.admins))
    }

    /**
     * Saves the new choice and, while sharing, applies it on the server at once (57.2): a removed
     * person loses access straight away. Choosing nobody stops sharing.
     */
    private fun applyAudience(next: LocationAudience) {
        val control = sharingControl ?: return
        _state.update { it.copy(audience = next, message = null) }
        viewModelScope.launch {
            val saved = try {
                control.saveAudience(next)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (!saved) {
                _state.update { it.copy(message = MSG_AUDIENCE_NOT_SAVED) }
                return@launch
            }
            if (!_state.value.sharingOn) return@launch
            if (next.isEmpty) {
                stopEverything()
                return@launch
            }
            val applied = try {
                publisher?.setAudience(next) ?: false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            _state.update { it.copy(message = if (applied) MSG_AUDIENCE_UPDATED else MSG_AUDIENCE_NOT_UPDATED) }
        }
    }

    /** The "Share my location" switch (57.1, 57.3). */
    fun onSharingToggled(on: Boolean) {
        if (sharingControl == null || publisher == null) return
        if (!on) {
            startAfterPermission = false
            viewModelScope.launch { stopEverything() }
            return
        }
        when {
            _state.value.audience.isEmpty -> _state.update { it.copy(message = MSG_CHOOSE_PEOPLE_FIRST) }
            _state.value.permissionGranted -> startSharing()
            _state.value.permission == LocationPermissionStatus.PERMANENTLY_DENIED ->
                _state.update { it.copy(message = MSG_OPEN_SETTINGS) }
            else -> {
                startAfterPermission = true
                _state.update { it.copy(showRationale = true, message = null) }
            }
        }
    }

    private fun startSharing() {
        val control = sharingControl ?: return
        try {
            control.start()
            _state.update { it.copy(message = MSG_SHARING_STARTED) }
        } catch (e: Exception) {
            // Android refuses a location service started from the background; never crash.
            _state.update { it.copy(message = MSG_SHARING_NOT_STARTED) }
        }
    }

    /** Stops the background updates and deletes the shared position. */
    private suspend fun stopEverything() {
        try {
            sharingControl?.stop()
        } catch (e: Exception) {
            // Not running; the server copy is still deleted below.
        }
        val stopped = try {
            publisher?.stopSharing() ?: false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        _state.update { it.copy(message = if (stopped) MSG_STOPPED else MSG_STOP_FAILED) }
    }

    fun stopSharing() {
        val live = publisher ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        try {
            sharingControl?.stop()
        } catch (e: Exception) {
            // Not running; the server copy is still deleted below.
        }
        viewModelScope.launch {
            val stopped = try {
                live.stopSharing()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            _state.update { it.copy(busy = false, message = if (stopped) MSG_STOPPED else MSG_STOP_FAILED) }
        }
    }

    fun onSendAlertClicked() {
        if (alerts == null) return
        _state.update { it.copy(showAlertConfirm = true) }
    }

    fun onAlertDismissed() {
        _state.update { it.copy(showAlertConfirm = false) }
    }

    fun onAlertConfirmed() {
        if (alerts == null || _state.value.alertSending || alertCountdownJob?.isActive == true) return
        val endsAt = System.currentTimeMillis() + ALERT_COUNTDOWN_MS
        _state.update { it.copy(showAlertConfirm = false, alertCountdownEndsAtMillis = endsAt, message = null) }
        alertCountdownJob = viewModelScope.launch {
            delay(ALERT_COUNTDOWN_MS)
            _state.update { it.copy(alertCountdownEndsAtMillis = null) }
            alertCountdownJob = null
            sendConfirmedAlert()
        }
    }

    /** Cancels before enqueueing, so no SOS is sent. */
    fun onAlertCountdownCancelled() {
        alertCountdownJob?.cancel()
        alertCountdownJob = null
        _state.update { it.copy(alertCountdownEndsAtMillis = null) }
    }

    private fun sendConfirmedAlert() {
        val queue = alerts ?: return
        if (_state.value.alertSending) return
        val alertId = pendingAlertId ?: newAlertId().also { pendingAlertId = it }
        _state.update { it.copy(alertSending = true, message = null) }
        viewModelScope.launch {
            val reading = try {
                repository?.lastKnown()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: _state.value.lastKnown
            val message = try {
                if (queue.queue(alertId, reading)) {
                    val outcome = queue.awaitOutcome(alertId, ALERT_WAIT_MS)
                    // No cell network: say that the simulated satellite channel was used (47.2).
                    val satellite = outcome != SosOutcome.Refused && queue.viaSatellite(alertId)
                    when (outcome) {
                        SosOutcome.Delivered -> (if (satellite) MSG_ALERT_SENT_SATELLITE else MSG_ALERT_SENT).also {
                            pendingAlertId = null
                            loadOpenAlerts()
                        }
                        // The outbox keeps sending it once the phone reconnects, even after Exit.
                        SosOutcome.Queued -> if (satellite) MSG_ALERT_QUEUED_SATELLITE else MSG_ALERT_QUEUED
                        SosOutcome.Refused -> MSG_ALERT_REFUSED.also {
                            pendingAlertId = null
                            queue.takeRefused()
                        }
                    }
                } else {
                    MSG_ALERT_FAILED
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MSG_ALERT_FAILED
            }
            _state.update { it.copy(alertSending = false, message = message) }
        }
    }

    /** Re-reads the open alerts; on failure keeps the last list rather than showing none. */
    fun loadOpenAlerts() {
        val source = canceller ?: return
        viewModelScope.launch {
            val open = try {
                source.openAlerts()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch
            }
            _state.update { it.copy(openAlerts = open) }
        }
    }

    fun onCancelAlertClicked(alertId: String) {
        if (canceller == null || _state.value.cancelling) return
        _state.update { it.copy(cancelConfirmId = alertId) }
    }

    fun onCancelAlertDismissed() {
        _state.update { it.copy(cancelConfirmId = null) }
    }

    /** Cancels the confirmed alert as a false alarm (15.2). */
    fun onCancelAlertConfirmed() {
        val source = canceller ?: return
        val alertId = _state.value.cancelConfirmId ?: return
        if (_state.value.cancelling) return
        _state.update { it.copy(cancelConfirmId = null, cancelling = true, message = null) }
        viewModelScope.launch {
            val cancelled = try {
                source.cancel(alertId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            _state.update {
                it.copy(
                    cancelling = false,
                    openAlerts = if (cancelled) it.openAlerts.filterNot { alert -> alert.id == alertId } else it.openAlerts,
                    message = if (cancelled) MSG_ALERT_CANCELLED else MSG_CANCEL_FAILED,
                )
            }
            loadOpenAlerts()
        }
    }

    fun onMessageShown() {
        _state.update { it.copy(message = null) }
    }

    companion object {
        val MSG_SAVED_CHOOSE_PEOPLE = UiText.Resource(R.string.location_saved_choose_people)
        val MSG_CHOOSE_PEOPLE_FIRST = UiText.Resource(R.string.location_choose_people_first)
        val MSG_SHARING_STARTED = UiText.Resource(R.string.location_sharing_started)
        val MSG_SHARING_NOT_STARTED = UiText.Resource(R.string.location_sharing_not_started)
        val MSG_AUDIENCE_UPDATED = UiText.Resource(R.string.location_audience_updated)
        val MSG_AUDIENCE_NOT_UPDATED = UiText.Resource(R.string.location_audience_not_updated)
        val MSG_AUDIENCE_NOT_SAVED = UiText.Resource(R.string.location_audience_not_saved)
        val MSG_SHARED = UiText.Resource(R.string.location_shared_with_chosen)
        val MSG_SAVED_NOT_SHARED = UiText.Resource(R.string.hidden_saved_on_this_device_but_not_shared_2b82)
        val MSG_SAVED = UiText.Resource(R.string.hidden_location_updated_and_saved_on_this_device_05ff)
        val MSG_UNAVAILABLE = UiText.Resource(R.string.hidden_couldn_t_get_your_location_check_that_862a)
        val MSG_NOT_AVAILABLE = UiText.Resource(R.string.hidden_location_isn_t_available_right_now_try_9957)
        val MSG_PERMISSION_NEEDED = UiText.Resource(R.string.hidden_location_permission_is_needed_to_update_your_3091)
        val MSG_DENIED = UiText.Resource(R.string.hidden_location_permission_was_not_given_tap_update_9bab)
        val MSG_OPEN_SETTINGS = UiText.Resource(R.string.hidden_location_is_turned_off_for_this_app_83e0)
        val MSG_STOPPED = UiText.Resource(R.string.hidden_stopped_sharing_your_location_eff8)
        val MSG_STOP_FAILED = UiText.Resource(R.string.hidden_couldn_t_stop_sharing_check_your_connection_89c1)
        val MSG_ALERT_SENT = UiText.Resource(R.string.hidden_emergency_alert_sent_to_your_trusted_contacts_cf71)
        val MSG_ALERT_FAILED = UiText.Resource(R.string.hidden_couldn_t_send_the_emergency_alert_check_1801)
        val MSG_ALERT_QUEUED =
            UiText.Resource(R.string.hidden_no_connection_right_now_your_emergency_alert_c5c0)
        val MSG_ALERT_REFUSED = UiText.Resource(R.string.hidden_your_emergency_alert_couldn_t_be_sent_3d7a)
        val MSG_ALERT_CANCELLED = UiText.Resource(R.string.hidden_alert_cancelled_false_alarm)
        val MSG_CANCEL_FAILED = UiText.Resource(R.string.hidden_alert_cancel_failed)

        /** 47.2: the alert also went to the simulated satellite channel; never claims a real one. */
        val MSG_ALERT_SENT_SATELLITE =
            UiText.Resource(R.string.hidden_emergency_alert_sent_via_simulated_satellite_5a1c)
        val MSG_ALERT_QUEUED_SATELLITE =
            UiText.Resource(R.string.hidden_no_cell_network_alert_waiting_for_simulated_satellite_8e2d)

        /** Delay before a manually triggered alert is queued; long enough to cancel a false tap. */
        const val ALERT_COUNTDOWN_MS = 5_000L

        /** How long the screen waits for delivery before saying the alert is queued. */
        const val ALERT_WAIT_MS = 10_000L
    }
}
