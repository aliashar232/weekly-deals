package ca.weeklydeals.app.data.sound

/** Whether the microphone is being listened to; set by [SoundAlertService], shown in Settings. */
enum class ListeningStatus { Off, Listening, Unavailable }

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
