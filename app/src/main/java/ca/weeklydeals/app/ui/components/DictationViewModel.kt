package ca.weeklydeals.app.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.speech.DictationFailure
import ca.weeklydeals.app.data.speech.DictationListener
import ca.weeklydeals.app.data.speech.SpeechDictation
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class DictationMessage { PERMISSION_DENIED, NOTHING_HEARD, LANGUAGE_UNAVAILABLE, FAILED }

data class DictationState(
    val fieldId: String? = null,
    val listening: Boolean = false,
    val message: DictationMessage? = null,
)

/** What a field should now show. Not replayed, so spoken text is never kept here. */
data class DictatedText(val fieldId: String, val value: String)

/** Adds [spoken] after whatever was already typed. */
internal fun appendSpoken(existing: String, spoken: String): String = when {
    existing.isBlank() -> spoken
    existing.last().isWhitespace() -> existing + spoken
    else -> "$existing $spoken"
}

/** One dictation at a time across every mic button; starting on a field ends any other (#49). */
class DictationViewModel(private val dictation: SpeechDictation) : ViewModel() {
    private val mutableState = MutableStateFlow(DictationState())
    val state: StateFlow<DictationState> = mutableState.asStateFlow()

    private val mutableText = MutableSharedFlow<DictatedText>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val text: SharedFlow<DictatedText> = mutableText.asSharedFlow()

    val available: Boolean by lazy {
        try {
            dictation.isAvailable()
        } catch (_: RuntimeException) {
            false
        }
    }

    // Each session gets a number, so a late callback can never write into a field after a cancel.
    private var session = 0
    private var stopTimeout: Job? = null

    fun start(fieldId: String, currentText: String, languageTag: String) {
        cancel()
        val started = session
        mutableState.value = DictationState(fieldId = fieldId, listening = true)
        val listener = object : DictationListener {
            override fun onPartial(text: String) {
                if (started == session) mutableText.tryEmit(DictatedText(fieldId, appendSpoken(currentText, text)))
            }

            override fun onFinal(text: String) {
                if (started != session) return
                mutableText.tryEmit(DictatedText(fieldId, appendSpoken(currentText, text)))
                finish(DictationState())
            }

            override fun onFailed(failure: DictationFailure) {
                if (started == session) finish(DictationState(fieldId = fieldId, message = failure.toMessage()))
            }
        }
        try {
            dictation.start(languageTag, listener)
        } catch (_: RuntimeException) {
            listener.onFailed(DictationFailure.OTHER)
        }
    }

    /** The stop button: keeps what was heard. The field stays locked until the final text arrives. */
    fun stop() {
        if (!state.value.listening) return
        dictation.stop()
        stopTimeout?.cancel()
        stopTimeout = viewModelScope.launch {
            delay(STOP_TIMEOUT_MS)
            cancel()
        }
    }

    /** Stops the microphone straight away. Safe to call at any time. */
    fun cancel() {
        session++
        stopTimeout?.cancel()
        stopTimeout = null
        dictation.cancel()
        mutableState.value = DictationState()
    }

    /** A field leaving the screen ends its own dictation, not one on another field. */
    fun cancelField(fieldId: String) {
        if (state.value.fieldId == fieldId) cancel()
    }

    fun permissionDenied(fieldId: String) {
        cancel()
        mutableState.value = DictationState(fieldId = fieldId, message = DictationMessage.PERMISSION_DENIED)
    }

    private fun finish(next: DictationState) {
        session++
        stopTimeout?.cancel()
        stopTimeout = null
        mutableState.value = next
    }

    private fun DictationFailure.toMessage() = when (this) {
        DictationFailure.NOTHING_HEARD -> DictationMessage.NOTHING_HEARD
        DictationFailure.LANGUAGE_UNAVAILABLE -> DictationMessage.LANGUAGE_UNAVAILABLE
        DictationFailure.PERMISSION -> DictationMessage.PERMISSION_DENIED
        DictationFailure.OTHER -> DictationMessage.FAILED
    }

    override fun onCleared() {
        cancel()
    }

    companion object {
        /** If the final text never comes, the field must not stay locked. */
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
