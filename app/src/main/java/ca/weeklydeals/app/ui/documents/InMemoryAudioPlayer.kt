package ca.weeklydeals.app.ui.documents

import android.media.MediaDataSource
import android.media.MediaPlayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R

/**
 * Feeds the player straight from decrypted bytes in memory, so audio is never written to a file.
 * [close] wipes the bytes it was given.
 */
class InMemoryMediaDataSource(private val bytes: ByteArray) : MediaDataSource() {
    @Volatile private var closed = false

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (closed || position < 0 || position >= bytes.size || size < 0 || offset < 0 || offset > buffer.size) return -1
        val count = minOf(size.toLong(), (bytes.size - position), (buffer.size - offset).toLong()).toInt()
        if (count <= 0) return if (size == 0) 0 else -1
        System.arraycopy(bytes, position.toInt(), buffer, offset, count)
        return count
    }

    override fun getSize(): Long = if (closed) -1L else bytes.size.toLong()

    override fun close() {
        closed = true
        bytes.fill(0)
    }
}

/** Play and pause for a saved voice note. Releases the player and wipes its copy when the preview closes. */
@Composable
fun InMemoryAudioPlayer(bytes: ByteArray, modifier: Modifier = Modifier) {
    var playing by remember(bytes) { mutableStateOf(false) }
    var failed by remember(bytes) { mutableStateOf(false) }
    val holder = remember(bytes) { arrayOfNulls<MediaPlayer>(1) }
    DisposableEffect(bytes) {
        onDispose {
            runCatching { holder[0]?.release() }
            holder[0] = null
        }
    }
    fun toggle() {
        val existing = holder[0]
        if (existing != null) {
            runCatching { if (existing.isPlaying) { existing.pause(); playing = false } else { existing.start(); playing = true } }
                .onFailure { failed = true; playing = false }
            return
        }
        // The source gets its own copy, which the data source wipes when the player is released.
        val player = MediaPlayer()
        runCatching {
            player.setDataSource(InMemoryMediaDataSource(bytes.copyOf()))
            player.setOnCompletionListener { playing = false }
            player.prepare()
            player.start()
            holder[0] = player
            playing = true
        }.onFailure { runCatching { player.release() }; failed = true; playing = false }
    }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = ::toggle, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("audioPlayPause")) {
            Text(stringResource(if (playing) R.string.hardening_audio_pause else R.string.hardening_audio_play))
        }
    }
    if (failed) Text(stringResource(R.string.hardening_audio_failed))
}
