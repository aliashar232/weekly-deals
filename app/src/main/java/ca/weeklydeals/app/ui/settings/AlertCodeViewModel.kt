package ca.weeklydeals.app.ui.settings

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.crypto.AlertCodeSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AlertCodeState(
    /** Null until the first check finishes. */
    val isSet: Boolean? = null,
    val busy: Boolean = false,
    val error: UiText? = null,
    val message: UiText? = null,
)

internal object AlertCodeMessages {
    val FORMAT: UiText = UiText.Resource(R.string.pin_alert_format)
    val MISMATCH: UiText = UiText.Resource(R.string.pin_alert_mismatch)
    val SAME_AS_PIN: UiText = UiText.Resource(R.string.pin_alert_same_as_pin)
    val FAILED: UiText = UiText.Resource(R.string.pin_alert_failed)
    val SAVED: UiText = UiText.Resource(R.string.pin_alert_saved)
    val CLEARED: UiText = UiText.Resource(R.string.pin_alert_cleared)
    val PIN_IS_ALERT_CODE: UiText = UiText.Resource(R.string.pin_alert_is_pin)
}

/**
 * Sets, changes or turns off the emergency alert code (backlog 12.1). The code is checked against
 * the Privacy PIN by [settings]; it is never kept in this state, logged or saved in plain text.
 */
class AlertCodeViewModel(private val settings: AlertCodeSettings) : ViewModel() {

    private val mutableState = MutableStateFlow(AlertCodeState())
    val state: StateFlow<AlertCodeState> = mutableState.asStateFlow()

    init {
        refresh()
    }

    /** Re-reads whether a code is set and clears any message; called each time the screen opens. */
    fun refresh() {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            val set = guarded { settings.isSet() } ?: false
            mutableState.update { it.copy(isSet = set, error = null, message = null) }
        }
    }

    fun save(code: String, confirmedCode: String) {
        if (mutableState.value.busy) return
        val error = when {
            code.length != CODE_LENGTH || !code.all { it in '0'..'9' } -> AlertCodeMessages.FORMAT
            confirmedCode != code -> AlertCodeMessages.MISMATCH
            else -> null
        }
        if (error != null) {
            mutableState.update { it.copy(error = error, message = null) }
            return
        }
        mutableState.update { it.copy(busy = true, error = null, message = null) }
        viewModelScope.launch {
            val saved = guarded { settings.set(code) }
            mutableState.update {
                when (saved) {
                    true -> it.copy(isSet = true, busy = false, message = AlertCodeMessages.SAVED)
                    false -> it.copy(busy = false, error = AlertCodeMessages.SAME_AS_PIN)
                    null -> it.copy(busy = false, error = AlertCodeMessages.FAILED)
                }
            }
        }
    }

    fun turnOff() {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, error = null, message = null) }
        viewModelScope.launch {
            val cleared = guarded { settings.clear() } != null
            mutableState.update {
                if (cleared) it.copy(isSet = false, busy = false, message = AlertCodeMessages.CLEARED)
                else it.copy(busy = false, error = AlertCodeMessages.FAILED)
            }
        }
    }

    /** Null when [block] failed (Keystore or storage); the screen then shows an error, never a crash. */
    private suspend fun <T> guarded(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    private companion object {
        const val CODE_LENGTH = 6
    }
}
