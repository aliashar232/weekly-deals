package ca.weeklydeals.app.data.sound

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder

/**
 * [AudioInput] over [AudioRecord]: mono 32-bit float PCM. `VOICE_RECOGNITION` is used because
 * it skips automatic gain control and noise suppression, which flatten the sharp onsets of a
 * gunshot or breaking glass. The caller must hold RECORD_AUDIO.
 */
class MicrophoneAudioInput : AudioInput {
    private var record: AudioRecord? = null

    // SoundAlertService checks RECORD_AUDIO before it starts listening.
    @SuppressLint("MissingPermission")
    override fun start(sampleRate: Int) {
        stop()
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, CHANNEL, ENCODING)
        if (minBuffer <= 0) throw AudioInputException("Unsupported audio format")
        val created = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                CHANNEL,
                ENCODING,
                // Room for about one second, so a slow classification never drops samples.
                maxOf(minBuffer, sampleRate * Float.SIZE_BYTES),
            )
        } catch (e: IllegalArgumentException) {
            throw AudioInputException("Microphone unavailable")
        } catch (e: SecurityException) {
            throw AudioInputException("Microphone permission missing")
        }
        if (created.state != AudioRecord.STATE_INITIALIZED) {
            created.release()
            throw AudioInputException("Microphone unavailable")
        }
        try {
            created.startRecording()
        } catch (e: IllegalStateException) {
            created.release()
            throw AudioInputException("Microphone unavailable")
        }
        record = created
    }

    override fun read(buffer: FloatArray, offset: Int, length: Int): Int {
        val active = record ?: throw AudioInputException("Microphone stopped")
        val read = active.read(buffer, offset, length, AudioRecord.READ_BLOCKING)
        // ERROR_DEAD_OBJECT and friends: another app or the system took the microphone away.
        if (read < 0) throw AudioInputException("Microphone read failed")
        return read
    }

    override fun stop() {
        val active = record ?: return
        record = null
        try {
            active.stop()
        } catch (e: IllegalStateException) {
            // Already stopped.
        }
        active.release()
    }

    private companion object {
        const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        const val ENCODING = AudioFormat.ENCODING_PCM_FLOAT
    }
}
