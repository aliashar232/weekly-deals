package ca.weeklydeals.app.data.sound

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.InputStream
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer

/**
 * [KeywordSpotter] on Vosk (backlog 39.1 / 39.3): offline speech recognition limited by a grammar
 * to the survivor's phrase, so everything else is heard as "[unk]". Audio and recognised words stay
 * in memory on the phone; nothing is logged, stored or uploaded.
 *
 * Recognition is English only, and a word the model does not know is dropped from the grammar, so
 * a phrase with such a word never matches (see docs/saad/voice-trigger.md).
 */
class VoskKeywordSpotter(model: Model, phrase: String) : KeywordSpotter {
    private val target = TriggerPhrases.normalise(phrase)
    private val recognizer = Recognizer(model, SAMPLE_RATE.toFloat(), TriggerPhrases.grammar(target))

    override val sampleRate: Int = SAMPLE_RATE

    override fun accept(pcm: ShortArray, length: Int): Boolean {
        // True means the end of an utterance: take the final result, else the running partial one,
        // so the phrase is caught without waiting for a pause.
        val json = if (recognizer.acceptWaveForm(pcm, length)) recognizer.result else recognizer.partialResult
        val heard = TriggerPhrases.recognizedText(json) ?: return false
        return TriggerPhrases.matches(heard, target)
    }

    override fun reset() {
        recognizer.reset()
    }

    override fun close() {
        recognizer.close()
    }

    companion object {
        const val SAMPLE_RATE = 16_000

        /**
         * Copies the model out of the APK on first use and loads it. Slow (seconds the first time,
         * then about a second) and memory hungry, so call it off the main thread and keep the
         * result. Throws [IOException] when the model is missing or cannot be read.
         */
        fun loadModel(context: Context): Model {
            // Kaldi's info messages would otherwise go to logcat.
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            val assets = context.applicationContext.assets
            val installer = VoskModelInstaller(
                list = { path -> assets.list(path) },
                open = { path -> assets.open(path) },
                target = File(context.noBackupFilesDir, VoskModelInstaller.ASSET_DIR),
            )
            return Model(installer.install().absolutePath)
        }
    }
}

/**
 * Copies the Vosk model from the APK's assets (put there by the `fetchVoskModel` Gradle task) to
 * app-private storage, because Vosk reads it from files. This replaces Vosk's
 * `StorageService.unpack`, which uses the external files folder and the main thread's handler.
 *
 * The copy is redone only when the asset `version` file changes (a new model), and that file is
 * written last, so a copy cut short is redone next time.
 */
class VoskModelInstaller(
    private val list: (String) -> Array<String>?,
    private val open: (String) -> InputStream,
    private val target: File,
    private val assetDir: String = ASSET_DIR,
) {
    /** Returns the folder holding the model, copying it first if needed. */
    fun install(): File {
        val wanted = open("$assetDir/$VERSION_FILE").use { it.readBytes().decodeToString().trim() }
        val marker = File(target, VERSION_FILE)
        if (marker.isFile && marker.readText().trim() == wanted) return target
        target.deleteRecursively()
        copy(assetDir, target)
        marker.writeText(wanted)
        return target
    }

    private fun copy(path: String, destination: File) {
        val children = list(path)
        if (children.isNullOrEmpty()) {
            if (path == "$assetDir/$VERSION_FILE") return
            destination.parentFile?.mkdirs()
            open(path).use { input -> destination.outputStream().use { input.copyTo(it) } }
            return
        }
        if (!destination.isDirectory && !destination.mkdirs()) throw IOException("Cannot create model folder")
        for (child in children) copy("$path/$child", File(destination, child))
    }

    companion object {
        /** Must match `assetDir` of the `fetchVoskModel` task in app/build.gradle.kts. */
        const val ASSET_DIR = "vosk-model-en"
        const val VERSION_FILE = "version"
    }
}
