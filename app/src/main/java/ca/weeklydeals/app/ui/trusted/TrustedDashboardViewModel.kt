package ca.weeklydeals.app.ui.trusted

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.annotation.StringRes
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import ca.weeklydeals.app.data.trusted.SupportedPerson
import ca.weeklydeals.app.data.trusted.TrustedDashboardGateway
import ca.weeklydeals.app.data.trusted.TrustedAlert
import ca.weeklydeals.app.data.trusted.TrustedAlertStatus
import ca.weeklydeals.app.data.trusted.AlertAcknowledgementResult
import ca.weeklydeals.app.data.trusted.TrustedLiveLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** One profile field the survivor chose to share (#31), with a readable label. */
data class SharedFieldUiModel(val key: String, @param:StringRes val labelRes: Int, val value: String)

/**
 * A paired survivor as the trusted dashboard shows them (#10, design doc 3.2.5.b). The server holds
 * no survivor name. Labels and relative times are resolved from resources in the UI.
 */
data class SupportedPersonUiModel(
    val pairingId: String,
    val conversationId: String,
    val sharedFields: List<SharedFieldUiModel>,
    val survivorUid: String,
    val lastSeenMinutes: Long? = null,
)

enum class AlertActionState { SENDING, ACKNOWLEDGED, UNAVAILABLE, ERROR }

/** The selected survivor's live location (#57, design doc 3.2.5.b). */
sealed interface LiveLocationState {
    /** No answer from the server yet. */
    data object Checking : LiveLocationState
    /** Not shared with this account right now. */
    data object NotShared : LiveLocationState
    data class Shared(val location: TrustedLiveLocation) : LiveLocationState
}

data class TrustedDashboardUiState(
    val people: List<SupportedPersonUiModel> = emptyList(),
    val loading: Boolean = true,
    val error: UiText? = null,
    val selectedPairingId: String? = null,
    val alerts: List<TrustedAlert> = emptyList(),
    val alertsLoading: Boolean = false,
    val alertsError: Boolean = false,
    val alertActions: Map<String, AlertActionState> = emptyMap(),
    val liveLocation: LiveLocationState = LiveLocationState.Checking,
) {
    val selectedPerson: SupportedPersonUiModel?
        get() = selectedPairingId?.let { id -> people.firstOrNull { it.pairingId == id } }
}

/**
 * Trusted-person dashboard (#10, #31.3): the survivors this account is paired with, when they were
 * last active (only if they turned sharing on), the profile fields they chose to share and, while
 * a survivor is selected, their live location if they share it with this account (#57).
 * [clock] is injectable so relative times are testable.
 */
class TrustedDashboardViewModel(
    private val gateway: TrustedDashboardGateway,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val mutableState = MutableStateFlow(TrustedDashboardUiState())
    val state = mutableState.asStateFlow()
    private var loadJob: Job? = null
    private var alertLoadJob: Job? = null
    private val acknowledgementJobs = mutableMapOf<String, Job>()
    private var liveLocationJob: Job? = null

    init { refresh() }

    fun refresh() {
        if (loadJob?.isActive == true) return
        refreshAlerts()
        loadJob = viewModelScope.launch {
            mutableState.update { it.copy(loading = true, error = null) }
            try {
                val people = withTimeout(LOAD_TIMEOUT_MS) { gateway.loadSupportedPeople() }
                val now = clock()
                val models = people.map { it.toUiModel(now) }
                mutableState.update { current ->
                    current.copy(
                        people = models,
                        selectedPairingId = current.selectedPairingId
                            ?.takeIf { id -> models.any { it.pairingId == id } },
                    )
                }
                if (state.value.selectedPairingId == null) stopLiveLocation()
            } catch (error: CancellationException) {
                if (error !is TimeoutCancellationException) throw error
                loadFailed(R.string.trusted_load_timeout)
            } catch (_: Exception) {
                loadFailed(R.string.trusted_load_connection)
            } finally {
                mutableState.update { it.copy(loading = false) }
            }
        }
    }

    private fun refreshAlerts() {
        if (alertLoadJob?.isActive == true) return
        alertLoadJob = viewModelScope.launch {
            mutableState.update { it.copy(alertsLoading = true, alertsError = false) }
            try {
                val alerts = withTimeout(LOAD_TIMEOUT_MS) { gateway.loadAlerts() }
                mutableState.update { it.copy(alerts = alerts) }
            } catch (cancelled: CancellationException) {
                if (cancelled !is TimeoutCancellationException) throw cancelled
                mutableState.update { it.copy(alerts = emptyList(), alertsError = true) }
            } catch (_: Exception) {
                mutableState.update { it.copy(alerts = emptyList(), alertsError = true) }
            } finally {
                mutableState.update { it.copy(alertsLoading = false) }
            }
        }
    }

    fun acknowledgeAlert(alertId: String) {
        val alert = state.value.alerts.firstOrNull { it.id == alertId } ?: return
        if (alert.status !in setOf(TrustedAlertStatus.ACTIVE, TrustedAlertStatus.ACKNOWLEDGED)
            || alert.acknowledgedByMe || acknowledgementJobs[alertId]?.isActive == true
        ) return
        acknowledgementJobs[alertId] = viewModelScope.launch {
            setAlertAction(alertId, AlertActionState.SENDING)
            try {
                when (withTimeout(LOAD_TIMEOUT_MS) { gateway.acknowledgeAlert(alertId) }) {
                    AlertAcknowledgementResult.Acknowledged -> {
                        mutableState.update { current ->
                            current.copy(alerts = current.alerts.map {
                                if (it.id == alertId) it.copy(acknowledgedByMe = true) else it
                            })
                        }
                        setAlertAction(alertId, AlertActionState.ACKNOWLEDGED)
                    }
                    AlertAcknowledgementResult.Unavailable -> setAlertAction(alertId, AlertActionState.UNAVAILABLE)
                }
            } catch (cancelled: CancellationException) {
                if (cancelled !is TimeoutCancellationException) throw cancelled
                setAlertAction(alertId, AlertActionState.ERROR)
            } catch (_: Exception) {
                setAlertAction(alertId, AlertActionState.ERROR)
            }
        }
    }

    private fun setAlertAction(id: String, action: AlertActionState) {
        mutableState.update { it.copy(alertActions = it.alertActions + (id to action)) }
    }

    fun selectPerson(pairingId: String) {
        val person = state.value.people.firstOrNull { it.pairingId == pairingId } ?: return
        if (state.value.selectedPairingId == pairingId && liveLocationJob?.isActive == true) return
        stopLiveLocation()
        mutableState.update { it.copy(selectedPairingId = pairingId) }
        liveLocationJob = viewModelScope.launch {
            gateway.observeLiveLocation(person.survivorUid)
                .catch { emit(null) }
                .collect { location ->
                    mutableState.update {
                        it.copy(liveLocation = location?.let(LiveLocationState::Shared) ?: LiveLocationState.NotShared)
                    }
                }
        }
    }

    fun clearSelection() {
        stopLiveLocation()
        mutableState.update { it.copy(selectedPairingId = null) }
    }

    // Nothing about one survivor's position may stay on screen once they are no longer selected.
    private fun stopLiveLocation() {
        liveLocationJob?.cancel()
        liveLocationJob = null
        mutableState.update { it.copy(liveLocation = LiveLocationState.Checking) }
    }

    // A failed refresh must not keep showing fields the survivor may have stopped sharing.
    private fun loadFailed(@StringRes message: Int) {
        stopLiveLocation()
        mutableState.update { it.copy(people = emptyList(), selectedPairingId = null, error = UiText.Resource(message)) }
    }

    private companion object {
        const val LOAD_TIMEOUT_MS = 15_000L
    }
}

/** Readable labels for the shareable profile fields, in display order (#31). */
internal val SHARED_FIELD_LABELS = linkedMapOf(
    "situationSummary" to R.string.trusted_field_situation,
    "documentsToGather" to R.string.trusted_field_documents,
    "emergencyAddress" to R.string.emergency_address,
    "medicalInfo" to R.string.trusted_field_medical,
)

internal fun SupportedPerson.toUiModel(now: Long) = SupportedPersonUiModel(
    pairingId = pairingId,
    conversationId = conversationId,
    sharedFields = SHARED_FIELD_LABELS.mapNotNull { (key, label) ->
        sharedFields[key]?.takeIf(String::isNotBlank)?.let { SharedFieldUiModel(key, label, it) }
    },
    survivorUid = partnerUid,
    lastSeenMinutes = lastSeenAt?.let { (now - it).coerceAtLeast(0) / 60_000 },
)
