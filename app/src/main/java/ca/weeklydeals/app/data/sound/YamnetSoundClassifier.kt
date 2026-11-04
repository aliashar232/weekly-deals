package ca.weeklydeals.app.data.sound

import android.content.Context
import com.google.mediapipe.tasks.audio.audioclassifier.AudioClassifier
import com.google.mediapipe.tasks.audio.core.RunningMode
import com.google.mediapipe.tasks.components.containers.AudioData
import com.google.mediapipe.tasks.core.BaseOptions

/**
 * On-device sound classification with Google's YAMNet model (521 AudioSet classes) through the
 * MediaPipe Audio Classifier (backlog 11.1 / 11.2). The model ships in `assets/yamnet.tflite`;
 * nothing is sent off the phone. Only the [SoundLabels] classes are scored (allowlist).
 */
class YamnetSoundClassifier private constructor(private val classifier: AudioClassifier) : SoundClassifier {

    override val sampleRate: Int = SAMPLE_RATE
    override val windowSamples: Int = WINDOW_SAMPLES

    private val format = AudioData.AudioDataFormat.builder()
        .setNumOfChannels(1)
        .setSampleRate(SAMPLE_RATE.toFloat())
        .build()

    override fun classify(window: FloatArray): List<SoundScore> {
        val audio = AudioData.create(format, window.size)
        audio.load(window)
        val result = classifier.classify(audio)
        // One result per 0.975 s of input; a window is exactly one, but take the best of any.
        return result.classificationResults()
            .flatMap { it.classifications() }
            .flatMap { it.categories() }
            .groupBy { it.categoryName() }
            .map { (label, categories) -> SoundScore(label, categories.maxOf { it.score() }) }
    }

    override fun close() {
        classifier.close()
    }

    companion object {
        const val MODEL_ASSET = "yamnet.tflite"
        const val SAMPLE_RATE = 16_000

        /** YAMNet's 0.975 s input window at 16 kHz. */
        const val WINDOW_SAMPLES = 15_600

        /** Loads the model; slow (tens of ms) and may throw if the asset is missing. */
        fun create(context: Context): YamnetSoundClassifier {
            val options = AudioClassifier.AudioClassifierOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL_ASSET).build())
                .setRunningMode(RunningMode.AUDIO_CLIPS)
                .setCategoryAllowlist(SoundLabels.labels)
                .setMaxResults(SoundLabels.labels.size)
                .setScoreThreshold(MIN_REPORTED_SCORE)
                .build()
            return YamnetSoundClassifier(AudioClassifier.createFromOptions(context.applicationContext, options))
        }

        /** Below every threshold in [SoundLabels]; keeps the result list short. */
        private const val MIN_REPORTED_SCORE = 0.1f
    }
}
