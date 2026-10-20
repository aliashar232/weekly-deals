package ca.weeklydeals.app.ui.settings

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
    val error: String? = null,
    val message: String? = null,
)

internal object AlertCodeMessages {
    const val FORMAT = "Enter six digits."
    const val MISMATCH = "Codes must match."
    const val SAME_AS_PIN = "Choose a code different from your Privacy PIN."
    const val FAILED = "The code couldn't be saved. Try again."
    const val SAVED = "Emergency alert code saved."
    const val CLEARED = "Emergency alert code turned off."
    const val PIN_IS_ALERT_CODE = "Choose a PIN different from your emergency alert code."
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
