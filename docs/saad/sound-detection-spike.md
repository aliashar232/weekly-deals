# Spike 11.1: on-device sound classification and Android microphone limits

**Decision:** Google's **YAMNet** model, run on the phone through the **MediaPipe Audio Classifier** (`com.google.mediapipe:tasks-audio`). It runs inside a `microphone` foreground service that the survivor turns on from the hidden app. Audio never leaves the phone and is never stored.

## Options considered

| Option | Verdict |
|---|---|
| **YAMNet + MediaPipe Audio Classifier** (chosen) | Pre-trained on AudioSet: 521 classes, including "Gunshot, gunfire", "Shatter", "Glass", "Smash, crash" and "Breaking". The model is a 4 MB float32 `.tflite` with its label list embedded. MediaPipe handles input formatting, and a category allowlist keeps the output to our classes. Free and offline. |
| YAMNet through plain TensorFlow Lite / LiteRT | Same model. We would write our own input and label handling, and gain nothing for that work. |
| A custom model (for example, fine-tuned on gunshot data) | Better accuracy is possible, but it needs a labelled dataset and training time this sprint doesn't have. Revisit if real-world false alarms are a problem. |
| Cloud classification (send audio to a server) | Rejected. It uploads audio from a survivor's home, needs a network connection exactly when one may be missing, and costs money (we are on the Spark plan). |
| Loudness threshold only (no ML) | Rejected. A dropped pan, a slammed door and music all trigger it. |

## How the model is used (`app/src/main/java/ca/weeklydeals/app/data/sound/`)

- `MicrophoneAudioInput` reads 16 kHz mono float PCM from `AudioRecord`, using the `VOICE_RECOGNITION` source. That source has no automatic gain control or noise suppression, which would blunt the sharp start of a gunshot.
- `SoundListener` builds a sliding 0.975 s window (15,600 samples, YAMNet's input size) and moves it forward in 0.4875 s hops.
  - **Energy gate:** windows quieter than RMS 0.01 (about −40 dBFS) are never classified. In a quiet room this skips almost every window, which keeps battery use low.
- `YamnetSoundClassifier` scores only the allowlisted labels.
- `SoundDetector` maps labels to the three categories using per-label thresholds (`SoundLabels`). It reports at most one detection every 30 s.
- `listenForEmergencies` (in `EmergencySoundMonitor.kt`) hands each detection to `AppContainer.onEmergencySoundDetected()`. That starts the team's 10-second cancellable countdown (`SoundAlertCountdown`, 11.3), which then queues the same SOS as the secret alert code. The outbox sends it through `sendDistressAlert`, so the admin dashboard (35.6) needed no changes.

## Threshold tuning (measured, not guessed)

The model in `assets/yamnet.tflite` was run in Python (LiteRT) using the same window, hop and energy gate as `SoundListener`. It was run over two public datasets:

- [SESA](https://zenodo.org/records/3519845): 585 surveillance clips labelled gunshot, explosion, siren or casual.
- [ESC-50](https://github.com/karolpiczak/ESC-50): glass breaking plus 18 everyday sound classes.

Results with the final thresholds:

| Clips | Count | Start the countdown |
|---|---|---|
| SESA gunshot | 101 | **63 (62 %)** |
| ESC-50 glass_breaking | 40 | **36 (90 %)** |
| SESA casual (street, speech, everyday noise) | 169 | 8 (5 %) |
| SESA siren | 106 | 0 |
| SESA explosion | 209 | about half, mostly as "Gunshot" (an emergency anyway) |
| ESC-50 can_opening / fireworks / thunderstorm | 10 each | 6 / 4 / 1 |
| ESC-50 footsteps, doors, clapping, keyboard, mouse, laughing, crying baby, dog, coughing, sneezing, clock alarm, siren, pouring water, sipping | 10 each | 0 |

What changed because of the measurements:

- **Gunshot labels lowered to 0.35, and "Cap gun" added at 0.40.** At 0.50 only 48 of 101 real gunshots were caught. Most of the gunshots still missed are distant or noisy recordings, which YAMNet hears mainly as "White noise".
- **"Explosion" and "Artillery fire" removed.** "Explosion" fires on 44 of 169 everyday clips, and "Artillery fire" on thunder.
- **Glass thresholds set:** "Glass" at 0.40, "Shatter" and "Breaking" at 0.25.

Gunshot thresholds compared:

| Gunshot thresholds | Gunshots caught | Everyday false alarms |
|---|---|---|
| 0.50 (first guess) | 48 / 101 | 5 / 169 |
| **0.35, plus Cap gun 0.40 (chosen)** | **63 / 101** | **8 / 169** |
| 0.30, plus Cap gun 0.35 | 68 / 101 | 10 / 169 |

Missing a real gunshot is worse than a false alarm the survivor can cancel. That is why the lower threshold was chosen, and why the countdown exists.

**Known gaps:**
- These are recordings played straight into the model. A phone hearing a sound from across a room, or through a pocket, will do worse.
- SESA's gunshots are mostly outdoor recordings from Freesound. Indoor gunshots, which sound different, are not covered.

## Android microphone limits

| Limit | What we do |
|---|---|
| Android 9+ blocks microphone capture by background apps. | Listening runs in a foreground service, `SoundAlertService`, declared `foregroundServiceType="microphone"`. |
| Android 11+ / 14+: a `microphone` foreground service can only start while the app is visible ("while-in-use"). It needs `RECORD_AUDIO` and `FOREGROUND_SERVICE_MICROPHONE`. A start from the background throws `ForegroundServiceStartNotAllowedException`. | The service is only started from the unlocked hidden app, when the survivor turns the switch on. It keeps running after Quick Exit and backgrounding. The service is not sticky, so after a reboot or the process being killed it stays off until the survivor turns it on again. |
| A foreground service must show an ongoing notification. | "Deal finder is on / Listening for in-store flash deals" on a low-importance channel, in cover wording (11.4). |
| Android 12+ shows a green microphone privacy indicator, and the privacy dashboard lists the app. | This cannot be hidden. The private Settings > Microphone access screen tells the survivor about it. |
| Android 13+ needs `POST_NOTIFICATIONS`. Without it, foreground-service notifications are hidden. | Listening still works. The countdown can then only be cancelled in the app, on the Alert countdown screen. |
| Another app (a phone call, a voice recorder) can take the microphone. `AudioRecord.read` then returns an error. | The listener stops, and the Settings status asks the survivor to turn sound alerts on again. |
| Pocket and bag muffling | Detection is weaker. The secret alert code and the manual "Send emergency alert" remain available. |
| Battery | The energy gate avoids inference in quiet rooms. Inference is about 10–30 ms per window on recent phones. |

## Disguise (11.4)

- **Where it's turned on:** only in the unlocked hidden app, under Settings > Microphone access. The cover's Settings has no microphone entry.
- **Notifications:** every notification uses deals wording.
  - "Deal finder is on" while listening.
  - A silent heads-up "Flash deal ending soon" with a **Not interested** button during the countdown. Silent so that no sound or vibration in the room gives the alert away.
- **Tapping a notification** opens the cover screen, never the hidden app.
- **In-app countdown:** only drawn over the unlocked survivor dashboard.

## Follow-ups (outside this story)

- **Role claim:** accounts created in the app don't get the `role` claim the callables check, so `sendDistressAlert` answers `permission-denied` and the SOS stays queued. That needs a server fix outside this story.
- **Notifying trusted contacts:** `sendDistressAlert` does not push to trusted contacts yet. That belongs to the SOS story.
- **Model upkeep:** the MediaPipe version is pinned in `gradle/libs.versions.toml`. The model file is `app/src/main/assets/yamnet.tflite`, from the MediaPipe model card (`yamnet/float32/1`).
- **Voice trigger (39.3 / 39.4):** the trigger phrase now shares this service and microphone stream. `MicrophoneListener` feeds each chunk to both detectors, and each feature has its own switch. See [voice-trigger.md](voice-trigger.md).
