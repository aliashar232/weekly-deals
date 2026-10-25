package ca.weeklydeals.app.ui.settings

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.auth.AuthManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * State of a PIN form. The PINs themselves stay in the screen's fields and are never part of
 * this state, so nothing here outlives the screen or reaches saved state.
 */
data class PinFormState(
    val busy: Boolean = false,
    val error: UiText? = null,
    /** Set once the PIN has changed; the form is then replaced by [PinMessages.CHANGED] or [PinMessages.RESET_DONE]. */
    val done: Boolean = false,
)

internal object PinMessages {
    val CURRENT_FORMAT: UiText = UiText.Resource(R.string.pin_current_format)
    val NEW_FORMAT: UiText = UiText.Resource(R.string.pin_new_format)
    val MISMATCH: UiText = UiText.Resource(R.string.pin_mismatch)
    val SAME_AS_CURRENT: UiText = UiText.Resource(R.string.pin_same_as_current)
    val WRONG_CURRENT: UiText = UiText.Resource(R.string.pin_wrong_current)
    val CHANGE_FAILED: UiText = UiText.Resource(R.string.pin_change_failed)
    val CHANGED: UiText = UiText.Resource(R.string.pin_changed)
    val PASSWORD_NEEDED: UiText = UiText.Resource(R.string.pin_password_needed)
    val WRONG_PASSWORD: UiText = UiText.Resource(R.string.pin_wrong_password)
    val RESET_FAILED: UiText = UiText.Resource(R.string.pin_reset_failed)
    val RESET_DONE: UiText = UiText.Resource(R.string.pin_reset_done)

    /** Checks the new PIN pair; null when both are fine. */
    fun newPinError(newPin: String, confirmedPin: String): UiText? = when {
        !AuthManager.isValidPin(newPin) -> NEW_FORMAT
        confirmedPin != newPin -> MISMATCH
        else -> null
    }
}

/**
 * Change Passcode (#42.1), in the real app's Settings. The current PIN is checked by
 * [changePin] (`AppContainer.changePin`), which re-wraps the same database key under the new
 * PIN; a wrong current PIN counts as a failed attempt there. Never logs or keeps a PIN.
 */
class ChangePinViewModel(
    private val changePin: suspend (currentPin: String, newPin: String) -> Boolean,
    /** The emergency alert code is checked first, so a PIN equal to it could never unlock (12.1). */
    private val isAlertCode: suspend (pin: String) -> Boolean = { false },
) : ViewModel() {

    private val mutableState = MutableStateFlow(PinFormState())
    val state: StateFlow<PinFormState> = mutableState.asStateFlow()

    /** A fresh form each time the screen opens; a check that is still running stays busy. */
    fun restart() {
        if (!mutableState.value.busy) mutableState.value = PinFormState()
    }

    fun submit(currentPin: String, newPin: String, confirmedPin: String) {
        if (mutableState.value.busy || mutableState.value.done) return
        val error = when {
            !AuthManager.isValidPin(currentPin) -> PinMessages.CURRENT_FORMAT
            else -> PinMessages.newPinError(newPin, confirmedPin)
                ?: PinMessages.SAME_AS_CURRENT.takeIf { newPin == currentPin }
        }
        if (error != null) {
            mutableState.value = PinFormState(error = error)
            return
        }
        mutableState.value = PinFormState(busy = true)
        viewModelScope.launch {
            mutableState.value = try {
                when {
                    isAlertCode(newPin) -> PinFormState(error = AlertCodeMessages.PIN_IS_ALERT_CODE)
                    changePin(currentPin, newPin) -> PinFormState(done = true)
                    else -> PinFormState(error = PinMessages.WRONG_CURRENT)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keystore or storage failure: the old PIN still works.
                PinFormState(error = PinMessages.CHANGE_FAILED)
            }
        }
    }
}
