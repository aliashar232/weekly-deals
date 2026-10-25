package ca.weeklydeals.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.auth.AuthError
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.ui.auth.AuthMessages
import ca.weeklydeals.app.ui.text.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Forgotten Privacy PIN (#42.2), in the cover app's account settings. The account password is
 * checked with [verifyPassword] (`AuthManager.verifyPassword`), then [resetPin]
 * (`AppContainer.resetForgottenPin`) erases what the old PIN protected and sets the new one.
 * Messages use ordinary account wording and never say what was erased or whose PIN it was.
 */
class ResetPinViewModel(
    private val verifyPassword: suspend (password: String) -> AuthResult<String>,
    private val resetPin: suspend (uid: String, newPin: String) -> Boolean,
    /** A new PIN equal to the emergency alert code could never unlock (12.1). */
    private val isAlertCode: suspend (pin: String) -> Boolean = { false },
) : ViewModel() {

    private val mutableState = MutableStateFlow(PinFormState())
    val state: StateFlow<PinFormState> = mutableState.asStateFlow()

    /** A fresh form each time the screen opens; a check that is still running stays busy. */
    fun restart() {
        if (!mutableState.value.busy) mutableState.value = PinFormState()
    }

    fun submit(password: String, newPin: String, confirmedPin: String) {
        if (mutableState.value.busy || mutableState.value.done) return
        val error = if (password.isEmpty()) PinMessages.PASSWORD_NEEDED else PinMessages.newPinError(newPin, confirmedPin)
        if (error != null) {
            mutableState.value = PinFormState(error = error)
            return
        }
        mutableState.value = PinFormState(busy = true)
        viewModelScope.launch {
            mutableState.value = try {
                if (isAlertCode(newPin)) {
                    mutableState.value = PinFormState(error = AlertCodeMessages.PIN_IS_ALERT_CODE)
                    return@launch
                }
                when (val verified = verifyPassword(password)) {
                    is AuthResult.Failure -> PinFormState(error = messageFor(verified.error))
                    is AuthResult.Success ->
                        if (resetPin(verified.value, newPin)) PinFormState(done = true)
                        else PinFormState(error = PinMessages.RESET_FAILED)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PinFormState(error = PinMessages.RESET_FAILED)
            }
        }
    }

    private fun messageFor(error: AuthError): UiText =
        if (error == AuthError.InvalidCredentials) PinMessages.WRONG_PASSWORD else AuthMessages.forError(error)
}
