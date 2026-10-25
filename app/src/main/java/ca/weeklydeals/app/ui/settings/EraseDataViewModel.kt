package ca.weeklydeals.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.auth.AuthManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class EraseDataError { PIN_FORMAT, WRONG_PIN, VERIFY_FAILED }

data class EraseDataState(
    val busy: Boolean = false,
    val error: EraseDataError? = null,
    /** Non-null after the eraser was attempted. Always leave the unlocked UI at this point. */
    val erased: Boolean? = null,
)

/** PIN verification is mandatory before any destructive callback is invoked. PINs are not retained. */
class EraseDataViewModel(
    private val verifyPin: suspend (String) -> Boolean,
    private val eraseData: suspend () -> Boolean,
) : ViewModel() {
    private val mutableState = MutableStateFlow(EraseDataState())
    val state: StateFlow<EraseDataState> = mutableState.asStateFlow()

    fun restart() {
        if (!mutableState.value.busy) mutableState.value = EraseDataState()
    }

    fun submit(pin: String, confirmed: Boolean) {
        if (!confirmed || mutableState.value.busy || mutableState.value.erased != null) return
        if (!AuthManager.isValidPin(pin)) {
            mutableState.value = EraseDataState(error = EraseDataError.PIN_FORMAT)
            return
        }
        mutableState.value = EraseDataState(busy = true)
        viewModelScope.launch {
            val verified = try {
                verifyPin(pin)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.value = EraseDataState(error = EraseDataError.VERIFY_FAILED)
                return@launch
            }
            if (!verified) {
                mutableState.value = EraseDataState(error = EraseDataError.WRONG_PIN)
                return@launch
            }
            // The eraser may already have removed keys before a later step fails, so both outcomes
            // return to the cover rather than leaving open screens holding references to the vault.
            val result = try {
                eraseData()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            mutableState.value = EraseDataState(erased = result)
        }
    }
}
