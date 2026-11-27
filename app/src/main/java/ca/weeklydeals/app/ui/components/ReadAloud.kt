package ca.weeklydeals.app.ui.components

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ca.weeklydeals.app.R
import java.util.Locale

/** Pure text preparation for read aloud (story 119). */
object ReadAloudText {
    const val MAX_CHUNK = 3000

    /** Collapses whitespace and removes characters a speech engine would read out loud. */
    fun clean(text: String): String =
        text.replace(Regex("[\\u2022*#_>|]+"), " ").replace(Regex("\\s+"), " ").trim()

    /** Splits [text] into pieces of at most [max] characters, preferring sentence and then word breaks. */
    fun chunks(text: String, max: Int = MAX_CHUNK): List<String> {
        var rest = clean(text)
        val out = mutableListOf<String>()
        while (rest.length > max) {
            val window = rest.substring(0, max)
            var cut = maxOf(window.lastIndexOf(". "), window.lastIndexOf("? "), window.lastIndexOf("! ")) + 1
            if (cut <= 0) cut = window.lastIndexOf(' ')
            if (cut <= 0) cut = max
            out += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) out += rest
        return out
    }
}

/**
 * Speaks text with the phone's own text-to-speech engine, preferring offline voices. Nothing is
 * recorded or sent by the app. Always call [shutdown] when the screen goes away.
 */
class ReadAloudController(context: Context, private val onDone: () -> Unit, private val onUnavailable: () -> Unit) {
    private var ready = false
    private var pending: List<String>? = null
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext) { status ->
        val engine = tts
        if (status != TextToSpeech.SUCCESS || engine == null) {
            onUnavailable()
        } else {
            val language = engine.setLanguage(Locale.getDefault())
            if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
                onUnavailable()
            } else {
                runCatching {
                    engine.voices?.firstOrNull {
                        !it.isNetworkConnectionRequired && it.locale.language == Locale.getDefault().language
                    }?.let { engine.voice = it }
                }
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) { if (utteranceId == LAST) onDone() }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = onDone()
                })
                ready = true
                pending?.let { speakChunks(it) }
                pending = null
            }
        }
    }

    fun speak(text: String) {
        val chunks = ReadAloudText.chunks(text)
        if (chunks.isEmpty()) return
        if (ready) speakChunks(chunks) else pending = chunks
    }

    private fun speakChunks(chunks: List<String>) {
        val engine = tts ?: return
        engine.stop()
        chunks.forEachIndexed { index, chunk ->
            val id = if (index == chunks.lastIndex) LAST else "part$index"
            engine.speak(chunk, TextToSpeech.QUEUE_ADD, null, id)
        }
    }

    fun stop() {
        pending = null
        tts?.stop()
    }

    fun shutdown() {
        pending = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private companion object { const val LAST = "last" }
}

/** A "Read aloud" / "Stop" toggle. Stops when the screen is left, the app goes to the background or locks. */
@Composable
fun ReadAloudButton(text: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var speaking by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    var controller by remember { mutableStateOf<ReadAloudController?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                controller?.stop()
                speaking = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            controller?.shutdown()
            controller = null
        }
    }
    OutlinedButton(
        onClick = {
            if (speaking) {
                controller?.stop()
                speaking = false
            } else {
                val active = controller ?: ReadAloudController(
                    context,
                    onDone = { speaking = false },
                    onUnavailable = { unavailable = true; speaking = false },
                ).also { controller = it }
                unavailable = false
                speaking = true
                active.speak(text)
            }
        },
        modifier = modifier.heightIn(min = 48.dp).testTag("readAloud"),
    ) {
        Text(
            stringResource(
                when {
                    unavailable -> R.string.readaloud_unavailable
                    speaking -> R.string.readaloud_stop
                    else -> R.string.readaloud_start
                },
            ),
        )
    }
}
