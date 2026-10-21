package ca.weeklydeals.app.data.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ca.weeklydeals.app.WeeklyDealsApplication

/** "Not interested" on the countdown notification: cancels the sound-triggered SOS (11.3). */
class SoundAlertCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as? WeeklyDealsApplication)?.container?.cancelSoundAlert()
    }
}
