package ca.weeklydeals.app.ui.safewalk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WalkingAloneUiState(
    val hold: HoldState = HoldState.Idle,
    val pinDialog: Boolean = false,
    val pinWrong: Boolean = false,
    val pinChecking: Boolean = false,
    /** Null until the alert was tried; then whether it could be queued. */
    val sent: Boolean? = null,
)

/**
 * Drives the "Walking alone" screen (story 110). [send] is the same SOS the manual button queues
 * after its own countdown. It runs on [sendScope], not the screen's scope, so leaving the screen
 * mid-countdown cannot drop it. Nothing here is logged.
 */
class WalkingAloneViewModel(
    private val verifyPin: suspend (String) -> Boolean,
    private val send: suspend () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val machine: HoldUntilSafeMachine = HoldUntilSafeMachine(),
    private val sendScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) : ViewModel() {
    private val _state = MutableStateFlow(WalkingAloneUiState())
    val state: StateFlow<WalkingAloneUiState> = _state.asStateFlow()
    private var ticker: Job? = null

    fun onFingerDown() {
        machine.fingerDown()
        publish()
    }

    fun onFingerUp() {
        machine.fingerUp(clock())
        publish()
        startTicker()
    }

    /** "+30 seconds" during the countdown (up to three times). Does nothing otherwise. */
    fun onExtend() {
        if (!machine.extend(clock())) return
        publish()
        startTicker()
    }

    private fun startTicker() {
        if (machine.state !is HoldState.Countdown) return
        ticker?.cancel()
        ticker = viewModelScope.launch {
            // The end can move while waiting (+30 seconds), so look again after each wait.
            while (true) {
                val countdown = machine.state as? HoldState.Countdown ?: return@launch
                val wait = countdown.endsAtMillis - clock()
                if (wait > 0) { delay(wait); continue }
                if (machine.tick(clock())) {
                    publish()
                    dispatchSend()
                }
                return@launch
            }
        }
    }

    fun onCancelRequested() {
        if (machine.state is HoldState.Countdown) _state.update { it.copy(pinDialog = true, pinWrong = false) }
    }

    fun onPinDismissed() {
        _state.update { it.copy(pinDialog = false, pinWrong = false) }
    }

    fun onPinSubmitted(pin: String) {
        if (_state.value.pinChecking) return
        _state.update { it.copy(pinChecking = true, pinWrong = false) }
        viewModelScope.launch {
            val correct = try {
                verifyPin(pin)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            val cancelled = machine.pinChecked(correct)
            if (cancelled) ticker?.cancel()
            _state.update {
                it.copy(
                    hold = machine.state,
                    pinChecking = false,
                    pinDialog = !cancelled && machine.state is HoldState.Countdown,
                    pinWrong = !cancelled && machine.state is HoldState.Countdown,
                )
            }
        }
    }

    /** Back, Quick Exit or leaving the screen: no alert while holding; during the countdown it goes now. */
    fun onLeave() {
        val shouldSend = machine.leave()
        ticker?.cancel()
        publish()
        if (shouldSend) dispatchSend()
    }

    fun onStartAgain() {
        machine.reset()
        _state.value = WalkingAloneUiState()
    }

    private fun publish() {
        _state.update { it.copy(hold = machine.state, pinDialog = it.pinDialog && machine.state is HoldState.Countdown) }
    }

    private fun dispatchSend() {
        sendScope.launch {
            val ok = try {
                send()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            _state.update { it.copy(sent = ok, pinDialog = false) }
        }
    }
}
