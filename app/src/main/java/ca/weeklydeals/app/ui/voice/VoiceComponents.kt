package ca.weeklydeals.app.ui.voice

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ca.weeklydeals.app.data.voice.VoiceChatContext
import ca.weeklydeals.app.data.voice.VoiceEnvelope
import ca.weeklydeals.app.data.voice.VoiceMessagingService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val LocalVoiceMessaging = staticCompositionLocalOf<VoiceMessagingService?> { null }
private fun elapsed(ms: Long) = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)

@Composable
fun VoiceComposer(chat: VoiceChatContext?, enabled: Boolean, dictating: Boolean, onBusy: (Boolean) -> Unit) {
    val service = LocalVoiceMessaging.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current
    val recorder = remember { VoiceRecorder(context.applicationContext) }
    var recording by remember { mutableStateOf(false) }
    var clip by remember { mutableStateOf<Pair<ByteArray, Long>?>(null) }
    var started by remember { mutableStateOf(0L) }
    var time by remember { mutableStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun cancel() { recorder.close(); recording = false; clip?.first?.fill(0); clip = null }
    fun stop() {
        if (!recording) return
        recording = false
        try { clip = recorder.stop() } catch (_: Exception) { error = "Recording could not be saved. Try recording again." }
    }
    fun start() {
        if (!enabled || chat == null || service == null || dictating || busy) return
        try {
            error = null
            recorder.start { stop() }
            started = android.os.SystemClock.elapsedRealtime(); time = 0; recording = true
        } catch (_: Exception) { error = "Microphone is unavailable. Check permission and stop any other recording." }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start() else error = "Microphone permission was denied. No recording was made."
    }
    LaunchedEffect(recording, busy) { onBusy(recording || busy) }
    LaunchedEffect(recording) {
        while (recording) {
            time = (android.os.SystemClock.elapsedRealtime() - started).coerceAtMost(VoiceEnvelope.MAX_DURATION_MS)
            if (time >= VoiceEnvelope.MAX_DURATION_MS) { stop(); break }
            delay(100)
        }
    }
    DisposableEffect(lifecycle, recorder) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) cancel() }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer); cancel(); onBusy(false) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (service == null && enabled) Text("Voice messages require configured Firebase Storage and the voice-message security rules.", style = MaterialTheme.typography.bodySmall)
        if (recording) Text("Recording ${elapsed(time)} / 2:00", modifier = Modifier.testTag("voiceTimer"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (clip == null) OutlinedButton(enabled = enabled && service != null && !dictating && !busy,
                onClick = {
                    if (recording) stop()
                    else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
                    else permission.launch(Manifest.permission.RECORD_AUDIO)
                }, modifier = Modifier.testTag("recordVoice")) { Text(if (recording) "Stop recording" else "Record voice note") }
            if (recording || clip != null) TextButton(enabled = !busy, onClick = { cancel() }, modifier = Modifier.testTag("cancelVoice")) { Text("Cancel") }
        }
        clip?.let { recorded ->
            key(recorded) { AudioPlayer({ recorded.first.copyOf() }, "Preview ${elapsed(recorded.second)}") }
            Button(enabled = enabled && !busy && chat != null && service != null, onClick = {
                busy = true; error = null
                scope.launch {
                    try { service!!.send(chat!!, recorded.first, recorded.second) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "Voice note was not sent. Retry the saved voice note below, or record again if it could not be saved." }
                    finally { recorded.first.fill(0); clip = null; busy = false }
                }
            }, modifier = Modifier.testTag("sendVoice")) { Text(if (busy) "Uploading and queuing…" else "Send voice note") }
        }
        if (busy) Text("Uploading encrypted audio. Delivery is pending until the message server confirms it.")
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("voiceError")) }
    }
}

@Composable
fun VoiceMessageCard(body: String, retry: (() -> Unit)? = null) {
    val envelope = remember(body) { VoiceEnvelope.parse(body) }
    val service = LocalVoiceMessaging.current
    if (envelope == null) { Text("This voice note cannot be opened."); return }
    if (service == null) Text("Voice note (${elapsed(envelope.durationMs)}). Audio storage is unavailable.")
    else key(body) { AudioPlayer({ service.load(envelope) }, "Voice note ${elapsed(envelope.durationMs)}") }
    retry?.let { TextButton(onClick = it, modifier = Modifier.testTag("retryVoice-${envelope.id}")) { Text("Retry sending") } }
}

@Composable
private fun AudioPlayer(load: suspend () -> ByteArray, label: String) {
    val scope = rememberCoroutineScope()
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var memory by remember { mutableStateOf<MemoryAudio?>(null) }
    var prepared by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableStateOf(0) }
    var duration by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val lifecycle = LocalLifecycleOwner.current
    fun release() { player?.release(); player = null; memory?.close(); memory = null; playing = false; prepared = false }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) release() }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer); release() }
    }
    LaunchedEffect(playing) {
        while (playing) { position = player?.currentPosition ?: 0; delay(150) }
    }
    Column {
        Text(label)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !loading, onClick = {
                if (prepared) {
                    if (playing) { player?.pause(); playing = false }
                    else { player?.start(); playing = true }
                } else scope.launch {
                    loading = true; error = null
                    try {
                        val data = load()
                        val source = MemoryAudio(data); memory = source
                        val media = MediaPlayer(); player = media
                        media.setDataSource(source)
                        media.setOnPreparedListener {
                            duration = it.duration
                            if (duration <= 0 || duration > 121_000) { error = "Invalid voice note duration."; release() }
                            else { prepared = true; it.start(); playing = true }
                            loading = false
                        }
                        media.setOnCompletionListener { playing = false; position = duration }
                        media.setOnErrorListener { _, _, _ -> error = "This audio could not be played."; loading = false; release(); true }
                        media.prepareAsync()
                    } catch (e: CancellationException) { release(); throw e }
                    catch (_: Exception) { release(); error = "Audio could not be loaded. Check your connection or try again." }
                    finally { if (player == null) loading = false }
                }
            }) { Text(if (loading) "Loading…" else if (playing) "Pause" else "Play") }
            Text("${elapsed(position.toLong())} / ${elapsed(duration.toLong())}")
        }
        Slider(value = position.toFloat().coerceIn(0f, maxOf(1, duration).toFloat()), valueRange = 0f..maxOf(1, duration).toFloat(), enabled = prepared,
            onValueChange = { value -> position = value.toInt(); player?.seekTo(position) })
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
fun VoiceMessageContent(body: String, messageId: String, outgoing: Boolean, status: ca.weeklydeals.app.data.local.entity.DeliveryStatus, chat: VoiceChatContext?) {
    val service = LocalVoiceMessaging.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val retry = if (outgoing && chat != null && service != null && !busy &&
        (status == ca.weeklydeals.app.data.local.entity.DeliveryStatus.FAILED || status == ca.weeklydeals.app.data.local.entity.DeliveryStatus.UPLOADING)) ({
        busy = true; error = null
        scope.launch {
            try { service.retry(chat, messageId) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Voice note could not be sent. Check your connection and pairing, then retry." }
            finally { busy = false }
        }
        Unit
    }) else null
    VoiceMessageCard(body, retry)
    if (busy) Text("Uploading and queuing encrypted audio…")
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}
