package ca.weeklydeals.app.data.fakecall

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.VibrationEffect
import android.os.VibratorManager

/** Plays the phone's default ringtone on a loop with a repeating vibration, until [stop]. */
class CallRinger(private val context: Context) {

    private var ringtone: Ringtone? = null

    fun start() {
        if (ringtone != null) return
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
            audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            isLooping = true
            play()
        }
        // Pattern: wait, buzz, pause, buzz, long pause. Index 0 repeats it until cancelled.
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            ?.vibrate(VibrationEffect.createWaveform(VIBRATION_PATTERN, 0))
    }

    fun stop() {
        ringtone?.stop()
        ringtone = null
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator?.cancel()
    }

    private companion object {
        val VIBRATION_PATTERN = longArrayOf(0, 800, 400, 800, 1600)
    }
}
