package ca.weeklydeals.app.ui.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.sensor.ShakeDetector
import ca.weeklydeals.app.data.voice.VoiceEnvelope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Listens for a firm shake only while this is composed (the unlocked hidden app) and the
 * activity is in front; the accelerometer is unregistered the moment it stops. A shake starts
 * [session]; the small indicator with Stop is shown while it records.
 */
@Composable
fun ShakeVoiceNoteHost(enabled: Boolean, session: ShakeVoiceNoteSession, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val state by session.state.collectAsStateWithLifecycle()

    DisposableEffect(enabled, lifecycle) {
        if (!enabled) return@DisposableEffect onDispose {}
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accelerometer = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val detector = ShakeDetector()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val v = event.values
                if (v.size >= 3 && detector.onSample(SystemClock.elapsedRealtime(), v[0], v[1], v[2]) && micGranted(context)) {
                    session.start()
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        var registered = false
        fun register() {
            if (registered || manager == null || accelerometer == null) return
            detector.reset()
            registered = manager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        }
        fun unregister() {
            if (registered) manager?.unregisterListener(listener)
            registered = false
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> register()
                Lifecycle.Event.ON_STOP -> unregister()
                else -> Unit
            }
        }
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) register()
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            unregister()
            // Switched off or the hidden app closed: keep what was recorded.
            session.stopAndSaveAsync()
        }
    }

    var elapsedMs by remember { mutableStateOf(0L) }
    LaunchedEffect(state.recording, state.startedAt) {
        while (state.recording) {
            elapsedMs = (SystemClock.elapsedRealtime() - state.startedAt).coerceIn(0, VoiceEnvelope.MAX_DURATION_MS)
            delay(500)
        }
    }
    LaunchedEffect(state.lastSaved) {
        if (state.lastSaved != null) {
            delay(4_000)
            session.clearNotice()
        }
    }

    if (state.recording || state.lastSaved != null) {
        Surface(
            modifier = modifier.testTag("shakeVoiceIndicator"),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 2.dp,
        ) {
            Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.recording) {
                    Text(
                        stringResource(R.string.night_extras_shake_recording, elapsedText(elapsedMs)),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    TextButton(
                        onClick = { scope.launch { session.stopAndSave() } },
                        modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 64.dp).testTag("shakeVoiceStop"),
                    ) { Text(stringResource(R.string.night_extras_shake_stop)) }
                } else {
                    Text(
                        stringResource(if (state.lastSaved == true) R.string.night_extras_shake_saved else R.string.night_extras_shake_failed),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

private fun micGranted(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private fun elapsedText(ms: Long) = "%d:%02d".format(ms / 60_000, (ms / 1000) % 60)
