package ca.weeklydeals.app.ui.location

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.location.SosOutcome
import ca.weeklydeals.app.data.location.SosQueue
import ca.weeklydeals.app.data.location.LiveLocationPublisher
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.location.LocationRepository
import ca.weeklydeals.app.data.location.LocationResult
import java.util.UUID
import kotlinx.coroutines.CancellationException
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
    val message: String? = null,
    val canShare: Boolean = false,
    val canSendAlert: Boolean = false,
    val showAlertConfirm: Boolean = false,
    val alertSending: Boolean = false,
) {
    val permissionGranted: Boolean
        get() = permission == LocationPermissionStatus.PRECISE || permission == LocationPermissionStatus.APPROXIMATE
}

/**
 * State holder for the hidden app's "Share location" screen (backlog 3.1-3.4).
 *
 * Any of the dependencies may be null (locked, or no Firebase); every action then degrades to a
 * message instead of crashing. Coordinates are never logged.
 */
class ShareLocationViewModel(
    private val repository: LocationRepository?,
    private val publisher: LiveLocationPublisher?,
    private val alerts: SosQueue?,
    private val newAlertId: () -> String = { UUID.randomUUID().toString() },
) : ViewModel() {

    private val _state = MutableStateFlow(
        ShareLocationUiState(canShare = publisher != null, canSendAlert = alerts != null),
    )
    val state: StateFlow<ShareLocationUiState> = _state.asStateFlow()

    /**
     * Reused until the alert is delivered or refused, so tapping again while it waits in the
     * outbox re-sends the same alert at once instead of creating a second one.
     */
    private var pendingAlertId: String? = null

    init {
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

    /** "Update my location": explains and asks for permission the first time, otherwise reads a fix. */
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
        } else {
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

    private suspend fun publish(reading: LocationReading): String {
        val live = publisher ?: return MSG_SAVED
        val shared = try {
            live.publish(reading)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        return if (shared) MSG_SHARED else MSG_SAVED_NOT_SHARED
    }

    fun stopSharing() {
        val live = publisher ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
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
        val queue = alerts ?: return
        if (_state.value.alertSending) return
        val alertId = pendingAlertId ?: newAlertId().also { pendingAlertId = it }
        _state.update { it.copy(showAlertConfirm = false, alertSending = true, message = null) }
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
                    when (queue.awaitOutcome(alertId, ALERT_WAIT_MS)) {
                        SosOutcome.Delivered -> MSG_ALERT_SENT.also { pendingAlertId = null }
                        // The outbox keeps sending it once the phone reconnects, even after Exit.
                        SosOutcome.Queued -> MSG_ALERT_QUEUED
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

    fun onMessageShown() {
        _state.update { it.copy(message = null) }
    }

    companion object {
        const val MSG_SHARED = "Shared with your trusted contacts"
        const val MSG_SAVED_NOT_SHARED = "Saved on this device, but not shared. Tap Update my location again when you're online."
        const val MSG_SAVED = "Location updated and saved on this device"
        const val MSG_UNAVAILABLE = "Couldn't get your location. Check that location is turned on and try again."
        const val MSG_NOT_AVAILABLE = "Location isn't available right now. Try again in a moment."
        const val MSG_PERMISSION_NEEDED = "Location permission is needed to update your location."
        const val MSG_DENIED = "Location permission was not given. Tap \"Update my location\" to try again."
        const val MSG_OPEN_SETTINGS = "Location is turned off for this app. Open settings to allow it."
        const val MSG_STOPPED = "Stopped sharing your location"
        const val MSG_STOP_FAILED = "Couldn't stop sharing. Check your connection and try again."
        const val MSG_ALERT_SENT = "Emergency alert sent to your trusted contacts"
        const val MSG_ALERT_FAILED = "Couldn't send the emergency alert. Check that you're signed in and try again."
        const val MSG_ALERT_QUEUED =
            "No connection right now. Your emergency alert is saved and will be sent as soon as you're back online."
        const val MSG_ALERT_REFUSED = "Your emergency alert couldn't be sent. Check that you're signed in, then send it again."

        /** How long the screen waits for delivery before saying the alert is queued. */
        const val ALERT_WAIT_MS = 10_000L
    }
}
