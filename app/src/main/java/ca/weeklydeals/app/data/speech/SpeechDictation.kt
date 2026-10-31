package ca.weeklydeals.app.data.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

enum class DictationFailure { NOTHING_HEARD, LANGUAGE_UNAVAILABLE, PERMISSION, OTHER }

interface DictationListener {
    fun onPartial(text: String)
    fun onFinal(text: String)
    fun onFailed(failure: DictationFailure)
}

/** Speech to text for the real app (#49). Implementations must keep the audio on the phone. */
interface SpeechDictation {
    fun isAvailable(): Boolean
    fun start(languageTag: String, listener: DictationListener)

    /** Stops the microphone and asks for the final text, which arrives on the listener. */
    fun stop()

    /** Stops the microphone at once and drops anything not yet delivered. */
    fun cancel()
}

/**
 * Uses only the on-device recognizer. The default [SpeechRecognizer] may send audio to a server,
 * so there is deliberately no fallback to it: without on-device support the mic button is hidden.
 * Call from the main thread. Transcripts are never logged.
 */
class AndroidSpeechDictation(private val context: Context) : SpeechDictation {
    private var recognizer: SpeechRecognizer? = null

    override fun isAvailable(): Boolean = SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    override fun start(languageTag: String, listener: DictationListener) {
        cancel()
        try {
            val session = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            recognizer = session
            session.setRecognitionListener(SessionListener(session, languageTag, listener))
            session.startListening(recognizerIntent(languageTag))
        } catch (_: RuntimeException) {
            cancel()
            listener.onFailed(DictationFailure.OTHER)
        }
    }

    override fun stop() {
        recognizer?.stopListening()
    }

    override fun cancel() {
        val session = recognizer ?: return
        recognizer = null
        session.cancel()
        session.destroy()
    }

    private fun recognizerIntent(languageTag: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    }

    private inner class SessionListener(
        private val session: SpeechRecognizer,
        private val languageTag: String,
        private val listener: DictationListener,
    ) : RecognitionListener {
        private fun current() = recognizer === session

        private fun Bundle?.bestText(): String? =
            this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf(String::isNotBlank)

        override fun onPartialResults(partialResults: Bundle?) {
            if (current()) partialResults.bestText()?.let(listener::onPartial)
        }

        override fun onResults(results: Bundle?) {
            if (!current()) return
            val text = results.bestText()
            cancel()
            if (text != null) listener.onFinal(text) else listener.onFailed(DictationFailure.NOTHING_HEARD)
        }

        override fun onError(error: Int) {
            if (!current()) return
            cancel()
            // A phone set to en-CA may only have the en-US pack: plain "en" uses whichever is installed.
            val language = languageTag.substringBefore('-')
            if (error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE && language != languageTag) {
                start(language, listener)
                return
            }
            listener.onFailed(
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> DictationFailure.NOTHING_HEARD
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> DictationFailure.PERMISSION
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                        DictationFailure.LANGUAGE_UNAVAILABLE
                    else -> DictationFailure.OTHER
                },
            )
        }

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
