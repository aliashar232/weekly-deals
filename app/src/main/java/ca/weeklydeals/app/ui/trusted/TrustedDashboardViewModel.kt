package ca.weeklydeals.app.ui.trusted

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.trusted.SupportedPerson
import ca.weeklydeals.app.data.trusted.TrustedDashboardGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** One profile field the survivor chose to share (#31), with a readable label. */
data class SharedFieldUiModel(val key: String, val label: String, val value: String)

/**
 * A paired survivor as the trusted dashboard shows them (#10, design doc 3.2.5.b). The server holds
 * no survivor name, so [label] uses the last four characters of their account id. [status] only
 * says what is known (the pairing was accepted); SOS alert status is a separate feature.
 */
data class SupportedPersonUiModel(
    val pairingId: String,
    val conversationId: String,
    val label: String,
    val status: String,
    val lastSeen: String,
    val sharedFields: List<SharedFieldUiModel>,
)

data class TrustedDashboardUiState(
    val people: List<SupportedPersonUiModel> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val selectedPairingId: String? = null,
) {
    val selectedPerson: SupportedPersonUiModel?
        get() = selectedPairingId?.let { id -> people.firstOrNull { it.pairingId == id } }
}

/**
 * Trusted-person dashboard (#10, #31.3): the survivors this account is paired with, when they were
 * last active (only if they turned sharing on) and the profile fields they chose to share.
 * [clock] is injectable so relative times are testable.
 */
class TrustedDashboardViewModel(
    private val gateway: TrustedDashboardGateway,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val mutableState = MutableStateFlow(TrustedDashboardUiState())
    val state = mutableState.asStateFlow()
    private var loadJob: Job? = null

    init { refresh() }

    fun refresh() {
        if (loadJob?.isActive == true) return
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
            } catch (error: CancellationException) {
                if (error !is TimeoutCancellationException) throw error
                loadFailed("The request timed out. Try again when connected.")
            } catch (_: Exception) {
                loadFailed("Could not load the people you support. Check your connection and try again.")
            } finally {
                mutableState.update { it.copy(loading = false) }
            }
        }
    }

    fun selectPerson(pairingId: String) {
        if (state.value.people.any { it.pairingId == pairingId }) {
            mutableState.update { it.copy(selectedPairingId = pairingId) }
        }
    }

    fun clearSelection() {
        mutableState.update { it.copy(selectedPairingId = null) }
    }

    // A failed refresh must not keep showing fields the survivor may have stopped sharing.
    private fun loadFailed(message: String) {
        mutableState.update { it.copy(people = emptyList(), selectedPairingId = null, error = message) }
    }

    private companion object {
        const val LOAD_TIMEOUT_MS = 15_000L
    }
}

internal const val CONNECTED_STATUS = "Connected"
internal const val LAST_SEEN_NOT_SHARED = "Hasn't shared when they were last active"

/** Readable labels for the shareable profile fields, in display order (#31). */
internal val SHARED_FIELD_LABELS = linkedMapOf(
    "situationSummary" to "Situation summary",
    "documentsToGather" to "Documents to gather",
    "medicalInfo" to "Medical information",
)

internal fun SupportedPerson.toUiModel(now: Long) = SupportedPersonUiModel(
    pairingId = pairingId,
    conversationId = conversationId,
    label = "Person · ${partnerUid.takeLast(4)}",
    status = CONNECTED_STATUS,
    lastSeen = lastSeenText(lastSeenAt, now),
    sharedFields = SHARED_FIELD_LABELS.mapNotNull { (key, label) ->
        sharedFields[key]?.takeIf(String::isNotBlank)?.let { SharedFieldUiModel(key, label, it) }
    },
)

internal fun lastSeenText(lastSeenAt: Long?, now: Long): String =
    if (lastSeenAt == null) LAST_SEEN_NOT_SHARED else "Last active ${relativeTime(lastSeenAt, now)}"

/** Coarse relative time; a timestamp ahead of [now] (clock skew) reads as "just now". */
internal fun relativeTime(then: Long, now: Long): String {
    val minutes = (now - then).coerceAtLeast(0) / 60_000
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "${plural(minutes, "minute")} ago"
        minutes < 24 * 60 -> "${plural(minutes / 60, "hour")} ago"
        else -> "${plural(minutes / (24 * 60), "day")} ago"
    }
}

private fun plural(count: Long, unit: String) = if (count == 1L) "1 $unit" else "$count ${unit}s"
