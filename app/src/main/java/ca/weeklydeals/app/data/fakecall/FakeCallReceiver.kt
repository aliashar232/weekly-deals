package ca.weeklydeals.app.data.fakecall

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Fires when the fake-call alarm goes off (63.2). It only posts the call notification: it does
 * not read the encrypted database or the AppContainer, so it works while the hidden app is
 * locked, after Quick Exit, and while the cover app is open (63.3).
 */
class FakeCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val caller = intent.getStringExtra(EXTRA_CALLER_NAME).orEmpty()
        // The waiting call has now rung, so the scheduling screen should stop showing it.
        SharedPreferencesFakeCallTimeStore(context).clear()
        IncomingCallNotifier(context).show(caller)
    }

    companion object {
        const val EXTRA_CALLER_NAME = "caller_name"
    }
}

/** Decline on the call notification. Stops the call screen too, if it is open. */
class FakeCallDeclineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        IncomingCallNotifier(context).hide()
        context.sendBroadcast(Intent(IncomingCallNotifier.ACTION_CALL_ENDED).setPackage(context.packageName))
    }
}
