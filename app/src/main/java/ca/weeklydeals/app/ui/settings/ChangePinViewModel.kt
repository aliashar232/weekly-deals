package ca.weeklydeals.app.ui.settings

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
    val error: String? = null,
    /** Set once the PIN has changed; the form is then replaced by [PinMessages.CHANGED] or [PinMessages.RESET_DONE]. */
    val done: Boolean = false,
)

internal object PinMessages {
    const val CURRENT_FORMAT = "Enter your current six-digit PIN."
    const val NEW_FORMAT = "Enter a six-digit PIN."
    const val MISMATCH = "PINs must match."
    const val SAME_AS_CURRENT = "Choose a PIN different from your current one."
    const val WRONG_CURRENT = "That isn't your current PIN."
    const val CHANGE_FAILED = "Your PIN couldn't be changed. Try again."
    const val CHANGED = "Your Privacy PIN has been changed. Use the new one from now on."
    const val PASSWORD_NEEDED = "Enter your account password."
    const val WRONG_PASSWORD = "That password is incorrect."
    const val RESET_FAILED = "Your PIN couldn't be reset on this phone."
    const val RESET_DONE = "Your new Privacy PIN is set."

    /** Checks the new PIN pair; null when both are fine. */
    fun newPinError(newPin: String, confirmedPin: String): String? = when {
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
