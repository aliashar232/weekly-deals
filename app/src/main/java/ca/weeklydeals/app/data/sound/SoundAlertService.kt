package ca.weeklydeals.app.data.sound

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.WeeklyDealsApplication
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.notifications.SoundListeningNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Listens to the microphone for emergency sounds while the survivor has turned it on
 * (backlog 11.2 - 11.4), and keeps listening after Quick Exit or backgrounding: that is exactly
 * when it is needed. Each detection goes to `AppContainer.onEmergencySoundDetected`, which starts
 * the cancellable countdown (11.3).
 *
 * It is a `microphone` foreground service, which Android only lets an app start while it is on
 * screen, so [start] must be called from the unlocked hidden app (private Settings > Microphone).
 * It stops when the survivor turns it off, signs out (alerts need a survivor account) or the
 * microphone fails. It is not sticky: after the process is killed it stays off until turned on
 * again, so it never starts listening on its own.
 *
 * Stopping only closes the microphone. A countdown that is already running is owned by
 * `AppContainer` and keeps going, so turning listening off cannot silently drop an alert.
 */
class SoundAlertService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var listening: Job? = null

    private val container by lazy { (application as WeeklyDealsApplication).container }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startListening()
            ACTION_STOP -> stopListening()
            else -> if (listening == null) stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun startListening() {
        if (listening != null) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fail("microphone permission missing")
            return
        }
        try {
            startForeground(
                SoundListeningNotifier.NOTIFICATION_ID,
                SoundListeningNotifier(this).listening(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (e: ForegroundServiceStartNotAllowedException) {
            fail("not allowed to start in the background")
            return
        } catch (e: SecurityException) {
            fail("microphone foreground service refused")
            return
        }
        container.setSoundListening(ListeningStatus.Listening)
        // The SOS goes out through Firebase; a fresh process may not have started it yet.
        container.connectFirebase()
        listening = scope.launch(Dispatchers.IO) {
            var classifier: SoundClassifier? = null
            try {
                classifier = YamnetSoundClassifier.create(this@SoundAlertService)
                listenForEmergencies(
                    SoundListener(MicrophoneAudioInput(), classifier, SoundDetector()),
                    onEmergencySoundDetected = container::onEmergencySoundDetected,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e::class.simpleName ?: "listener failed")
            } finally {
                classifier?.close()
            }
        }
        // Alerts need a signed-in survivor; stop listening once the account signs out.
        scope.launch {
            container.authManager.authState.first { it == AuthState.SignedOut }
            stopListening()
        }
    }

    private fun stopListening() {
        listening?.cancel()
        listening = null
        container.setSoundListening(ListeningStatus.Off)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun fail(reason: String) {
        if (BuildConfig.DEBUG) Log.w(TAG, "Sound listening stopped: $reason")
        listening = null
        container.setSoundListening(ListeningStatus.Unavailable)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        listening = null
        if (container.soundListening.value == ListeningStatus.Listening) {
            container.setSoundListening(ListeningStatus.Off)
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "ca.weeklydeals.app.sound.START"
        const val ACTION_STOP = "ca.weeklydeals.app.sound.STOP"
        private const val TAG = "SoundAlerts"

        /** Call only while the app is in the foreground (Android's rule for microphone services). */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, SoundAlertService::class.java).setAction(ACTION_START))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, SoundAlertService::class.java).setAction(ACTION_STOP))
        }
    }
}
