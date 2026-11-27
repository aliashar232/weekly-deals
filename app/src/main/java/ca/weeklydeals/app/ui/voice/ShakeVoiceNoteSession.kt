package ca.weeklydeals.app.ui.voice

import android.content.Context
import ca.weeklydeals.app.data.local.entity.DocCategory
import ca.weeklydeals.app.data.repository.DocumentRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** What the discreet recording indicator shows. */
data class ShakeNoteState(
    val recording: Boolean = false,
    /** `SystemClock.elapsedRealtime()` when the recording began. */
    val startedAt: Long = 0L,
    /** True for a moment after a note was saved, false after a failed save, null otherwise. */
    val lastSaved: Boolean? = null,
)

/**
 * Shake-to-record (#123): drives the existing in-memory [VoiceRecorder] and saves the clip into
 * the encrypted document vault ([DocumentRepository], AES-GCM, SQLCipher index). The audio only
 * ever exists in anonymous memory and then in ciphertext; there is never a plaintext file.
 *
 * Lives in the app container so locking can call [flushForLock] first: the vault closes during
 * `lock()`, and whatever was recorded must be saved before that.
 */
class ShakeVoiceNoteSession(
    context: Context,
    private val documents: () -> DocumentRepository?,
) {
    private val recorder = VoiceRecorder(context.applicationContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private val mutable = MutableStateFlow(ShakeNoteState())
    val state: StateFlow<ShakeNoteState> = mutable.asStateFlow()

    /** Starts recording; false when the vault is locked, already recording, or the mic is busy. */
    fun start(): Boolean = synchronized(lock) {
        if (mutable.value.recording || documents() == null) return false
        try {
            recorder.start { scope.launch { stopAndSave() } }
        } catch (_: Exception) {
            recorder.close()
            return false
        }
        mutable.value = ShakeNoteState(recording = true, startedAt = android.os.SystemClock.elapsedRealtime())
        true
    }

    /** Stop, tap, time limit and leaving the screen all come here. Safe to call when idle. */
    suspend fun stopAndSave() {
        val clip = finish() ?: return
        mutable.value = ShakeNoteState(lastSaved = save(clip))
    }

    /** For disposal paths that have no coroutine scope of their own. */
    fun stopAndSaveAsync() {
        scope.launch { stopAndSave() }
    }

    /** Called by `AppContainer.lock()` before the vault closes. Blocks briefly; only when recording. */
    fun flushForLock() {
        val clip = finish() ?: return
        val saved = runCatching { runBlocking(Dispatchers.IO) { save(clip) } }.getOrDefault(false)
        mutable.value = ShakeNoteState(lastSaved = saved)
    }

    fun clearNotice() {
        if (!mutable.value.recording) mutable.value = ShakeNoteState()
    }

    private fun finish(): Pair<ByteArray, Long>? = synchronized(lock) {
        if (!mutable.value.recording) return null
        mutable.value = ShakeNoteState()
        try {
            recorder.stop()
        } catch (_: Exception) {
            recorder.close()
            null
        }
    }

    private suspend fun save(clip: Pair<ByteArray, Long>): Boolean {
        val repo = documents()
        if (repo == null) {
            clip.first.fill(0)
            return false
        }
        return try {
            // add() zero-fills the bytes whether or not it succeeds.
            repo.add(fileName(), "audio/mp4", clip.first, DocCategory.OTHER)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private fun fileName(): String =
        "Voice note " + SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(Date()) + ".m4a"
}
