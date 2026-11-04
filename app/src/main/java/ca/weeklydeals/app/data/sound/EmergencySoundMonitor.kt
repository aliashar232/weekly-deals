package ca.weeklydeals.app.data.sound

/** Whether the microphone is being listened to; set by [SoundAlertService], shown in Settings. */
enum class ListeningStatus { Off, Listening, Unavailable }

/**
 * What [SoundAlertService] listens for. Each has its own opt-in switch in private Settings; the
 * service runs while at least one is on, and both share one microphone stream.
 */
enum class ListeningFeature {
    /** Gunshots, breaking glass and crashes (backlog 11.2). */
    Sounds,

    /** The survivor's own trigger phrase (backlog 39.3). */
    Phrase,
}

/**
 * Connects the detector (backlog 11.2) to the countdown (11.3): runs [listener] and reports every
 * detection to [onEmergencySoundDetected], which in the app is
 * `AppContainer.onEmergencySoundDetected`. That countdown takes no sound category, and ignores
 * detections while it is already counting down or cooling down.
 *
 * Blocks on the microphone like [SoundListener.run]; returns only by cancellation or by throwing
 * [AudioInputException].
 */
suspend fun listenForEmergencies(listener: SoundListener, onEmergencySoundDetected: () -> Boolean) {
    listener.run { onEmergencySoundDetected() }
}

/**
 * The shared loop's version (backlog 11.2 and 39.4): emergency sounds go to
 * [onEmergencySoundDetected] and the trigger phrase to [onVoiceTriggerDetected]. In the app both
 * start the same cancellable countdown, so a sound and the phrase heard together start it once.
 */
suspend fun listenForEmergencies(
    listener: MicrophoneListener,
    onEmergencySoundDetected: () -> Boolean,
    onVoiceTriggerDetected: () -> Boolean,
) {
    listener.run(
        onSound = { onEmergencySoundDetected() },
        onPhrase = { onVoiceTriggerDetected() },
    )
}
