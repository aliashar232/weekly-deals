package ca.weeklydeals.app.data.sound

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where [SoundAlertCountdown] is. */
sealed interface SoundAlertState {
    data object Idle : SoundAlertState

    /** Counting down; the alert goes out at [endsAtMillis] (wall clock) unless cancelled. */
    data class Counting(val endsAtMillis: Long) : SoundAlertState

    /** An alert was just sent; new detections are ignored until this ends. */
    data object CoolingDown : SoundAlertState
}

/**
 * Turns a detected emergency sound (backlog 11.3) into an SOS after a short countdown the survivor
 * can cancel. The detector (11.2) calls [onSoundDetected]; the cover-worded notification calls
 * [cancel]. When the countdown ends, [send] queues the same SOS as the secret alert code, which
 * goes to the survivor's trusted people and admins only (design doc 3.2.5.a.i). It never calls
 * emergency services (1.1.2).
 *
 * After an alert is sent, detections are ignored for [cooldownMillis], so one loud event cannot
 * send a string of alerts. Nothing is logged. Safe to call from any thread.
 */
class SoundAlertCountdown(
    private val scope: CoroutineScope,
    private val send: suspend () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val countdownMillis: Long = COUNTDOWN_MS,
    private val cooldownMillis: Long = COOLDOWN_MS,
) {
    private val lock = Any()
    private val _state = MutableStateFlow<SoundAlertState>(SoundAlertState.Idle)
    val state: StateFlow<SoundAlertState> = _state.asStateFlow()
    private var countdown: Job? = null

    /** Starts the countdown. Returns false when one is already running or cooling down. */
    fun onSoundDetected(): Boolean = synchronized(lock) {
        if (_state.value != SoundAlertState.Idle) return false
        _state.value = SoundAlertState.Counting(clock() + countdownMillis)
        countdown = scope.launch {
            delay(countdownMillis)
            fire()
        }
        true
    }

    /** Stops a running countdown so nothing is sent. Returns false when there was none. */
    fun cancel(): Boolean = synchronized(lock) {
        if (_state.value !is SoundAlertState.Counting) return false
        countdown?.cancel()
        countdown = null
        _state.value = SoundAlertState.Idle
        true
    }

    private suspend fun fire() {
        synchronized(lock) {
            if (_state.value !is SoundAlertState.Counting) return
            _state.value = SoundAlertState.CoolingDown
        }
        try {
            send()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A failed send must never crash the cover; the cooldown still applies.
        }
        delay(cooldownMillis)
        synchronized(lock) {
            countdown = null
            _state.value = SoundAlertState.Idle
        }
    }

    companion object {
        const val COUNTDOWN_MS = 10_000L
        const val COOLDOWN_MS = 5 * 60_000L
    }
}
