package ca.weeklydeals.app.ui.trusted

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import ca.weeklydeals.app.data.trusted.LastSeenSharingGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** [enabled] shows as off until the server answers: nothing is shared by default. */
data class LastSeenSharingUiState(
    val enabled: Boolean = false,
    val loading: Boolean = true,
    val saving: Boolean = false,
    val error: UiText? = null,
)

/**
 * The survivor's last-seen sharing switch (#10, design doc 3.2.5.b). Off by default; while off the
 * server stores no last-seen time. A change shows immediately and is rolled back if the server
 * rejects it, so the switch never claims a setting the server does not have.
 */
class LastSeenSharingViewModel(
    private val gateway: LastSeenSharingGateway,
) : ViewModel() {
    private val mutableState = MutableStateFlow(LastSeenSharingUiState())
    val state = mutableState.asStateFlow()

    init { load() }

    private fun load() {
        viewModelScope.launch {
            try {
                val enabled = withTimeout(REQUEST_TIMEOUT_MS) { gateway.isEnabled() }
                mutableState.update { it.copy(enabled = enabled, error = null) }
            } catch (error: CancellationException) {
                if (error !is TimeoutCancellationException) throw error
                mutableState.update { it.copy(error = UiText.Resource(R.string.trusted_last_seen_load_error)) }
            } catch (_: Exception) {
                mutableState.update { it.copy(error = UiText.Resource(R.string.trusted_last_seen_load_error)) }
            } finally {
                mutableState.update { it.copy(loading = false) }
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        val current = state.value
        if (current.loading || current.saving || current.enabled == enabled) return
        val previous = current.enabled
        mutableState.update { it.copy(enabled = enabled, saving = true, error = null) }
        viewModelScope.launch {
            try {
                withTimeout(REQUEST_TIMEOUT_MS) { gateway.setEnabled(enabled) }
            } catch (error: CancellationException) {
                if (error !is TimeoutCancellationException) throw error
                saveFailed(previous)
            } catch (_: Exception) {
                saveFailed(previous)
            } finally {
                mutableState.update { it.copy(saving = false) }
            }
        }
    }

    private fun saveFailed(previous: Boolean) {
        mutableState.update {
            it.copy(enabled = previous, error = UiText.Resource(R.string.trusted_last_seen_save_error))
        }
    }

    private companion object {
        const val REQUEST_TIMEOUT_MS = 15_000L
    }
}
