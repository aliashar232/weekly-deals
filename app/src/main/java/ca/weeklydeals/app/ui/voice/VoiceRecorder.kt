package ca.weeklydeals.app.ui.voice

import android.content.Context
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import ca.weeklydeals.app.data.voice.VoiceEnvelope
import java.io.FileDescriptor

/** AAC/M4A recorded to anonymous RAM, never a plaintext file or an external activity. */
class VoiceRecorder(private val context: Context, private val durationLimitMs: Int = VoiceEnvelope.MAX_DURATION_MS.toInt()) : AutoCloseable {
    private var recorder: MediaRecorder? = null
    private var descriptor: FileDescriptor? = null
    private var started = 0L
    fun start(onLimit: () -> Unit) {
        require(durationLimitMs in 1..VoiceEnvelope.MAX_DURATION_MS.toInt())
        close()
        val fd = Os.memfd_create("weekly-deals-voice", 0)
        descriptor = fd
        try {
            val created = MediaRecorder(context)
            recorder = created
            created.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioChannels(1)
                setAudioEncodingBitRate(64000)
                setOutputFile(fd)
                setMaxDuration(durationLimitMs)
                setMaxFileSize((VoiceEnvelope.MAX_BYTES - 28).toLong())
                setOnInfoListener { _, what, _ ->
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED || what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) onLimit()
                }
                prepare(); start()
            }
            started = SystemClock.elapsedRealtime()
        } catch (e: Exception) { close(); throw e }
    }
    fun stop(): Pair<ByteArray, Long> {
        val current = recorder ?: error("Recording is not running.")
        try {
            current.stop()
            val duration = (SystemClock.elapsedRealtime() - started).coerceIn(1, durationLimitMs.toLong())
            current.release(); recorder = null
            val fd = checkNotNull(descriptor)
            Os.lseek(fd, 0, OsConstants.SEEK_SET)
            val bytes = ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.dup(fd)).use { it.readBytes() }
            require(bytes.isNotEmpty() && bytes.size <= VoiceEnvelope.MAX_BYTES - 28)
            return bytes to duration
        } finally { close() }
    }
    override fun close() {
        recorder?.apply { runCatching { stop() }; release() }
        recorder = null
        descriptor?.let { runCatching { Os.close(it) } }; descriptor = null
    }
}
