package ca.weeklydeals.app.data.fakecall

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.core.content.ContextCompat
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.fakecall.IncomingCallScreen
import kotlinx.coroutines.delay

/**
 * The full-screen fake call (63.2): caller name, Answer and Decline, with the default ringtone
 * and a repeating vibration. It looks like a generic phone call with no app branding, shows over
 * the lock screen, lives in its own task and stays out of Recents. It never opens the hidden
 * app: Decline and End just finish it and the person is back wherever they were.
 */
class IncomingCallActivity : ComponentActivity() {

    private var model by mutableStateOf<IncomingCallModel?>(null)
    private val ringer by lazy { CallRinger(this) }
    private val notifier by lazy { IncomingCallNotifier(this) }

    private val callEnded = object : BroadcastReceiver() {
        // Decline on the notification while this screen is up.
        override fun onReceive(context: Context, intent: Intent) {
            model?.decline()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ContextCompat.registerReceiver(
            this,
            callEnded,
            IntentFilter(IncomingCallNotifier.ACTION_CALL_ENDED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        startCall(intent)
        setContent {
            val current = model
            if (current != null) {
                val state by current.state.collectAsState()
                LaunchedEffect(current) {
                    while (true) {
                        current.tick(SystemClock.elapsedRealtime())
                        delay(TICK_MILLIS)
                    }
                }
                LaunchedEffect(state.phase) {
                    when (state.phase) {
                        CallPhase.RINGING -> Unit
                        CallPhase.IN_CALL -> {
                            ringer.stop()
                            notifier.hide()
                        }
                        CallPhase.ENDED -> {
                            ringer.stop()
                            notifier.hide()
                            finishAndRemoveTask()
                        }
                    }
                }
                IncomingCallScreen(
                    callerName = current.callerName,
                    state = state,
                    onAnswer = { current.answer(SystemClock.elapsedRealtime()) },
                    onDecline = current::decline,
                    onEnd = current::end,
                )
            }
        }
    }

    /** A second call while this screen is open starts over with the new caller. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ringer.stop()
        startCall(intent)
    }

    private fun startCall(intent: Intent) {
        val caller = intent.getStringExtra(FakeCallReceiver.EXTRA_CALLER_NAME)
            ?.takeIf { it.isNotBlank() } ?: getString(R.string.call_unknown_caller)
        // The notification's looping sound must stop now: this screen rings (or is answered) itself.
        notifier.hide()
        val now = SystemClock.elapsedRealtime()
        val next = IncomingCallModel(caller, now)
        model = next
        if (intent.getBooleanExtra(EXTRA_ANSWER, false)) {
            next.answer(now)
        } else {
            ringer.start()
        }
    }

    override fun onDestroy() {
        ringer.stop()
        unregisterReceiver(callEnded)
        if (isFinishing) notifier.hide()
        super.onDestroy()
    }

    companion object {
        /** True when Answer was tapped on the notification: start in the "in call" view. */
        const val EXTRA_ANSWER = "answer"

        private const val TICK_MILLIS = 500L
    }
}
