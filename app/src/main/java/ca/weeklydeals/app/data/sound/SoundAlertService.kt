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
import ca.weeklydeals.app.data.settings.PrivateSettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.vosk.Model

/**
 * Listens to the microphone while the survivor has turned on sound alerts (backlog 11.2 - 11.4)
 * and/or listening for her trigger phrase (39.3), and keeps listening after Quick Exit or
 * backgrounding: that is exactly when it is needed. Both features share one microphone stream
 * ([MicrophoneListener]); each detection goes to `AppContainer`, which starts the same
 * cancellable countdown (11.3, 39.4).
 *
 * It is a `microphone` foreground service, which Android only lets an app start while it is on
 * screen, so [start] must be called from the unlocked hidden app (private Settings > Microphone
 * access or Voice trigger phrase). It runs while at least one feature is on, and stops when both
 * are turned off, the survivor signs out (alerts need a survivor account) or the microphone fails.
 * It is not sticky: after the process is killed it stays off until turned on again, so it never
 * starts listening on its own.
 *
 * Stopping only closes the microphone. A countdown that is already running is owned by
 * `AppContainer` and keeps going, so turning listening off cannot silently drop an alert.
 */
class SoundAlertService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The features turned on; the loop restarts the microphone whenever this changes. */
    private val features = MutableStateFlow<Set<ListeningFeature>>(emptySet())

    @Volatile
    private var listening: Job? = null

    /** The speech model, loaded on the first phrase start; only touched by the listening job. */
    private var voskModel: Model? = null

    private val container by lazy { (application as WeeklyDealsApplication).container }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val feature = intent?.getStringExtra(EXTRA_FEATURE)
            ?.let { name -> ListeningFeature.entries.firstOrNull { it.name == name } }
            ?: ListeningFeature.Sounds
        when (intent?.action) {
            ACTION_START -> startListening(feature)
            ACTION_STOP -> stopListening(feature)
            else -> if (listening == null) stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun startListening(feature: ListeningFeature) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            featureFailed(feature, "microphone permission missing")
            return
        }
        // Every startForegroundService call needs its own startForeground, even when already running.
        try {
            startForeground(
                SoundListeningNotifier.NOTIFICATION_ID,
                SoundListeningNotifier(this).listening(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (e: ForegroundServiceStartNotAllowedException) {
            featureFailed(feature, "not allowed to start in the background")
            return
        } catch (e: SecurityException) {
            featureFailed(feature, "microphone foreground service refused")
            return
        }
        report(feature, ListeningStatus.Listening)
        features.update { it + feature }
        if (listening != null) return
        // The SOS goes out through Firebase; a fresh process may not have started it yet.
        container.connectFirebase()
        listening = scope.launch(Dispatchers.IO) {
            try {
                // A fresh process has not read the saved phrase yet.
                try {
                    container.privateSettingsStore.load()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The phrase then reads as empty, and phrase listening reports itself off.
                }
                combine(features, container.privateSettingsStore.state) { on, settings -> on to settings.triggerPhrase }
                    .distinctUntilChanged()
                    // A change stops the previous loop, closing the microphone, before the next starts.
                    .collectLatest { (on, phrase) -> if (on.isNotEmpty()) listen(on, phrase) }
            } finally {
                voskModel?.close()
                voskModel = null
            }
        }
        // Alerts need a signed-in survivor; stop listening once the account signs out.
        scope.launch {
            container.authManager.authState.first { it == AuthState.SignedOut }
            stopAll()
        }
    }

    /** One run of the microphone loop for [on]; returns when a feature fails or by cancellation. */
    private suspend fun listen(on: Set<ListeningFeature>, phrase: String) {
        if (ListeningFeature.Phrase !in on) {
            // Frees the speech model's memory while only sounds are listened for.
            voskModel?.close()
            voskModel = null
        }
        var classifier: SoundClassifier? = null
        var detector: TriggerPhraseDetector? = null
        try {
            if (ListeningFeature.Sounds in on) {
                classifier = try {
                    YamnetSoundClassifier.create(this)
                } catch (e: Exception) {
                    featureFailed(ListeningFeature.Sounds, "sound model unavailable")
                    return
                }
            }
            if (ListeningFeature.Phrase in on) {
                if (!PrivateSettingsStore.isValidTriggerPhrase(phrase)) {
                    // Removed, or forgotten on sign-out: nothing to listen for.
                    report(ListeningFeature.Phrase, ListeningStatus.Off)
                    features.update { it - ListeningFeature.Phrase }
                    stopIfIdle()
                    return
                }
                detector = try {
                    val model = voskModel ?: VoskKeywordSpotter.loadModel(this).also { voskModel = it }
                    TriggerPhraseDetector(VoskKeywordSpotter(model, phrase))
                } catch (e: Exception) {
                    featureFailed(ListeningFeature.Phrase, "speech model unavailable")
                    return
                }
            }
            listenForEmergencies(
                MicrophoneListener(MicrophoneAudioInput(), classifier?.let { SoundWindow(it, SoundDetector()) }, detector),
                onEmergencySoundDetected = container::onEmergencySoundDetected,
                onVoiceTriggerDetected = container::onVoiceTriggerDetected,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The microphone failed or was taken away: everything that used it stops.
            fail(e::class.simpleName ?: "listener failed")
        } finally {
            classifier?.close()
            detector?.close()
        }
    }

    private fun stopListening(feature: ListeningFeature) {
        report(feature, ListeningStatus.Off)
        features.update { it - feature }
        stopIfIdle()
    }

    private fun stopAll() {
        for (feature in features.value) report(feature, ListeningStatus.Off)
        features.value = emptySet()
        stopIfIdle()
    }

    /** One feature could not start; the other keeps listening if it is on. */
    private fun featureFailed(feature: ListeningFeature, reason: String) {
        if (BuildConfig.DEBUG) Log.w(TAG, "${feature.name} listening stopped: $reason")
        report(feature, ListeningStatus.Unavailable)
        features.update { it - feature }
        stopIfIdle()
    }

    /** The microphone itself failed, so every feature stops. */
    private fun fail(reason: String) {
        if (BuildConfig.DEBUG) Log.w(TAG, "Listening stopped: $reason")
        for (feature in features.value) report(feature, ListeningStatus.Unavailable)
        features.value = emptySet()
        stopIfIdle()
    }

    private fun stopIfIdle() {
        if (features.value.isNotEmpty()) return
        listening?.cancel()
        listening = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun report(feature: ListeningFeature, status: ListeningStatus) {
        when (feature) {
            ListeningFeature.Sounds -> container.setSoundListening(status)
            ListeningFeature.Phrase -> container.setPhraseListening(status)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        listening = null
        if (container.soundListening.value == ListeningStatus.Listening) {
            container.setSoundListening(ListeningStatus.Off)
        }
        if (container.phraseListening.value == ListeningStatus.Listening) {
            container.setPhraseListening(ListeningStatus.Off)
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "ca.weeklydeals.app.sound.START"
        const val ACTION_STOP = "ca.weeklydeals.app.sound.STOP"
        const val EXTRA_FEATURE = "feature"
        private const val TAG = "SoundAlerts"

        /** Call only while the app is in the foreground (Android's rule for microphone services). */
        fun start(context: Context, feature: ListeningFeature = ListeningFeature.Sounds) {
            context.startForegroundService(intent(context, ACTION_START, feature))
        }

        fun stop(context: Context, feature: ListeningFeature = ListeningFeature.Sounds) {
            context.startService(intent(context, ACTION_STOP, feature))
        }

        private fun intent(context: Context, action: String, feature: ListeningFeature) =
            Intent(context, SoundAlertService::class.java).setAction(action).putExtra(EXTRA_FEATURE, feature.name)
    }
}
