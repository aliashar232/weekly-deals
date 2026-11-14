package ca.weeklydeals.app.data.fakecall

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class CallPhase { RINGING, IN_CALL, ENDED }

enum class CallEndReason { DECLINED, MISSED, HUNG_UP }

data class IncomingCallState(
    val phase: CallPhase = CallPhase.RINGING,
    val elapsedSeconds: Int = 0,
    val endReason: CallEndReason? = null,
)

/**
 * The call screen's state (63.2): ringing, then an answered call with a running timer, then
 * ended. Times are passed in (the screen uses the elapsed-time clock), so it is a plain
 * JVM-testable class. Ringing stops by itself after [ringTimeoutMillis].
 */
class IncomingCallModel(
    val callerName: String,
    private val startedAtMillis: Long,
    private val ringTimeoutMillis: Long = DEFAULT_RING_TIMEOUT_MILLIS,
) {
    private val mutableState = MutableStateFlow(IncomingCallState())
    val state: StateFlow<IncomingCallState> = mutableState.asStateFlow()

    private var answeredAtMillis = 0L

    fun answer(nowMillis: Long) {
        if (mutableState.value.phase != CallPhase.RINGING) return
        answeredAtMillis = nowMillis
        mutableState.value = IncomingCallState(CallPhase.IN_CALL)
    }

    fun decline() {
        if (mutableState.value.phase != CallPhase.RINGING) return
        mutableState.value = IncomingCallState(CallPhase.ENDED, endReason = CallEndReason.DECLINED)
    }

    fun end() {
        val current = mutableState.value
        if (current.phase != CallPhase.IN_CALL) return
        mutableState.value = current.copy(phase = CallPhase.ENDED, endReason = CallEndReason.HUNG_UP)
    }

    /** Moves the timer on, or ends an unanswered call that rang too long. */
    fun tick(nowMillis: Long) {
        val current = mutableState.value
        when (current.phase) {
            CallPhase.RINGING ->
                if (nowMillis - startedAtMillis >= ringTimeoutMillis) {
                    mutableState.value = IncomingCallState(CallPhase.ENDED, endReason = CallEndReason.MISSED)
                }
            CallPhase.IN_CALL ->
                mutableState.value = current.copy(elapsedSeconds = ((nowMillis - answeredAtMillis) / 1000).toInt().coerceAtLeast(0))
            CallPhase.ENDED -> Unit
        }
    }

    companion object {
        const val DEFAULT_RING_TIMEOUT_MILLIS = 45_000L

        /** "mm:ss", the way a phone shows call time. */
        fun formatDuration(totalSeconds: Int): String =
            "%02d:%02d".format(java.util.Locale.ROOT, totalSeconds / 60, totalSeconds % 60)
    }
}
