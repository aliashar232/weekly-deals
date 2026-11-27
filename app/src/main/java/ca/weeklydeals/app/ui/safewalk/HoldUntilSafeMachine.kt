package ca.weeklydeals.app.ui.safewalk

/** Where the "Hold while you walk" button is. */
sealed interface HoldState {
    /** Nothing is happening. */
    data object Idle : HoldState

    /** The finger is down. Nothing is sent while it stays there. */
    data object Holding : HoldState

    /** The finger lifted; the alert goes out at [endsAtMillis] unless cancelled with the PIN. */
    data class Countdown(val endsAtMillis: Long, val extensionsUsed: Int = 0) : HoldState

    /** The alert was started. This happens once. */
    data object Fired : HoldState
}

/**
 * Hold-until-safe (story 110) as a plain state machine, with no clock or coroutines of its own:
 * the caller passes the time in. While the finger is down nothing happens. Lifting starts a
 * countdown of [countdownMillis]; only a right PIN stops it, a wrong PIN leaves it running. When it
 * ends, [tick] reports it exactly once so the alert is sent exactly once.
 */
class HoldUntilSafeMachine(private val countdownMillis: Long = COUNTDOWN_MS) {
    var state: HoldState = HoldState.Idle
        private set

    /** The finger went down. Ignored while counting down (only the PIN stops that) or after the alert. */
    @Synchronized
    fun fingerDown() {
        if (state == HoldState.Idle) state = HoldState.Holding
    }

    /** The finger lifted (or the touch was interrupted): the countdown starts. */
    @Synchronized
    fun fingerUp(nowMillis: Long) {
        if (state == HoldState.Holding) state = HoldState.Countdown(nowMillis + countdownMillis)
    }

    /**
     * "+30 seconds": pushes the end of the countdown back by [EXTENSION_MS], once per press, at most
     * [MAX_EXTENSIONS] times. Only works while the countdown is still running; returns whether it was applied.
     */
    @Synchronized
    fun extend(nowMillis: Long): Boolean {
        val current = state as? HoldState.Countdown ?: return false
        if (nowMillis >= current.endsAtMillis || current.extensionsUsed >= MAX_EXTENSIONS) return false
        state = current.copy(endsAtMillis = current.endsAtMillis + EXTENSION_MS, extensionsUsed = current.extensionsUsed + 1)
        return true
    }

    /** Returns true exactly once: the first time it is called at or after the end of the countdown. */
    @Synchronized
    fun tick(nowMillis: Long): Boolean {
        val current = state as? HoldState.Countdown ?: return false
        if (nowMillis < current.endsAtMillis) return false
        state = HoldState.Fired
        return true
    }

    /**
     * The result of checking the Privacy PIN. A right PIN during the countdown stops it and returns
     * true; a wrong PIN, or a PIN that arrives after the alert started, changes nothing.
     */
    @Synchronized
    fun pinChecked(correct: Boolean): Boolean {
        if (!correct || state !is HoldState.Countdown) return false
        state = HoldState.Idle
        return true
    }

    /**
     * Back, Quick Exit or leaving the screen. While holding it ends quietly and no alert is sent.
     * During the countdown the finger has already lifted without the PIN, so the alert starts now
     * and this returns true once; nothing else sends it afterwards.
     */
    @Synchronized
    fun leave(): Boolean {
        return when (state) {
            HoldState.Holding -> {
                state = HoldState.Idle
                false
            }
            is HoldState.Countdown -> {
                state = HoldState.Fired
                true
            }
            else -> false
        }
    }

    /** Back to the start after the alert, for another walk. */
    @Synchronized
    fun reset() {
        state = HoldState.Idle
    }

    companion object {
        const val COUNTDOWN_MS = 10_000L
        const val EXTENSION_MS = 30_000L
        const val MAX_EXTENSIONS = 3
    }
}
