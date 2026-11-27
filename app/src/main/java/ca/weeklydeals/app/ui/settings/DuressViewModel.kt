package ca.weeklydeals.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.crypto.DuressConfig
import ca.weeklydeals.app.data.crypto.DuressSetResult
import ca.weeklydeals.app.data.crypto.DuressSettings
import ca.weeklydeals.app.ui.text.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DuressState(
    /** Null until the first check finishes. */
    val isSet: Boolean? = null,
    val busy: Boolean = false,
    val silentAlert: Boolean = false,
    /** The saved decoy names; empty means the screen shows its editable defaults. */
    val config: DuressConfig = DuressConfig(),
    val error: UiText? = null,
    val message: UiText? = null,
)

/**
 * Sets, changes or removes the duress PIN, and edits what the decoy space shows (story 92).
 * The PIN goes straight to [settings]; it is never kept in this state, logged or saved in plain text.
 */
class DuressViewModel(private val settings: DuressSettings) : ViewModel() {

    private val mutableState = MutableStateFlow(DuressState())
    val state: StateFlow<DuressState> = mutableState.asStateFlow()

    init {
        refresh()
    }

    /** Re-reads the saved state and clears any message; called each time the screen opens. */
    fun refresh() {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            val set = guarded { settings.isSet() } ?: false
            val config = guarded { settings.config() } ?: DuressConfig()
            mutableState.update {
                it.copy(isSet = set, config = config, silentAlert = config.silentAlert, error = null, message = null)
            }
        }
    }

    fun save(pin: String, confirmed: String) {
        if (mutableState.value.busy) return
        val error = when {
            pin.length != PIN_LENGTH || !pin.all { it in '0'..'9' } -> FORMAT
            confirmed != pin -> MISMATCH
            else -> null
        }
        if (error != null) {
            mutableState.update { it.copy(error = error, message = null) }
            return
        }
        mutableState.update { it.copy(busy = true, error = null, message = null) }
        viewModelScope.launch {
            val result = guarded { settings.set(pin) } ?: DuressSetResult.Failed
            mutableState.update {
                when (result) {
                    DuressSetResult.Saved -> it.copy(isSet = true, busy = false, message = SAVED)
                    DuressSetResult.SameAsPrivacyPin -> it.copy(busy = false, error = SAME_AS_PIN)
                    DuressSetResult.SameAsAlertCode -> it.copy(busy = false, error = SAME_AS_ALERT)
                    DuressSetResult.Failed -> it.copy(busy = false, error = FAILED)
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
                if (cleared) it.copy(isSet = false, busy = false, message = CLEARED)
                else it.copy(busy = false, error = FAILED)
            }
        }
    }

    /** The silent-alert switch saves at once; it keeps the decoy names that were already saved. */
    fun setSilentAlert(on: Boolean) {
        if (mutableState.value.busy) return
        val previous = mutableState.value
        mutableState.update { it.copy(silentAlert = on, error = null, message = null) }
        viewModelScope.launch {
            val saved = guarded { settings.saveConfig(previous.config.copy(silentAlert = on)) } == true
            mutableState.update {
                if (saved) it.copy(config = it.config.copy(silentAlert = on))
                else it.copy(silentAlert = previous.silentAlert, error = FAILED)
            }
        }
    }

    /** Saves the decoy contact names and note titles; blank boxes are dropped. */
    fun saveDecoy(contactNames: List<String>, noteTitles: List<String>) {
        if (mutableState.value.busy) return
        val next = DuressConfig(mutableState.value.silentAlert, contactNames, noteTitles).cleaned()
        mutableState.update { it.copy(busy = true, error = null, message = null) }
        viewModelScope.launch {
            val saved = guarded { settings.saveConfig(next) } == true
            mutableState.update {
                if (saved) it.copy(busy = false, config = next, message = DECOY_SAVED)
                else it.copy(busy = false, error = DECOY_FAILED)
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
        const val PIN_LENGTH = 6
        val FORMAT: UiText = UiText.Resource(R.string.duress_format)
        val MISMATCH: UiText = UiText.Resource(R.string.duress_mismatch)
        val SAME_AS_PIN: UiText = UiText.Resource(R.string.duress_same_as_pin)
        val SAME_AS_ALERT: UiText = UiText.Resource(R.string.duress_same_as_alert)
        val FAILED: UiText = UiText.Resource(R.string.duress_failed)
        val SAVED: UiText = UiText.Resource(R.string.duress_saved)
        val CLEARED: UiText = UiText.Resource(R.string.duress_cleared)
        val DECOY_SAVED: UiText = UiText.Resource(R.string.duress_decoy_saved)
        val DECOY_FAILED: UiText = UiText.Resource(R.string.duress_decoy_failed)
    }
}
