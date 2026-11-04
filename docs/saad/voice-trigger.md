# 39.3 / 39.4: Voice trigger on the phone

**What it does:** when the survivor turns on **Listen for my phrase**, the phone listens for the trigger phrase she saved (39.2). Hearing it starts the same 10-second cancel countdown as sound alerts (#15 / 11.3). Speech is recognised on the phone with **Vosk**; audio never leaves the device and is never stored.

This follows the 39.1 research: Vosk, opt-in, off by default, a `microphone` foreground service started from the visible app, cover wording, and the existing countdown on a match.

## How it works (`app/src/main/java/ca/weeklydeals/app/data/sound/`)

- **One microphone, two features.** Only one recording can usefully use the microphone at a time. So sound alerts (11.2) and the phrase share one loop, `MicrophoneListener`, in the existing `SoundAlertService`.
  - Each chunk read from `MicrophoneAudioInput` (16 kHz mono float) goes to both:
    - `SoundWindow`: YAMNet, unchanged from 11.2.
    - `TriggerPhraseDetector`: the chunk is converted to 16-bit PCM first (`toPcm16`).
  - Each feature has its own switch. The service runs while at least one is on. Turning one on or off restarts the loop with the new set.
  - If one model fails to load, only that feature reports "stopped"; the other keeps listening. If the microphone itself fails, both stop.
- **Recognition.** `VoskKeywordSpotter` makes a Vosk `Recognizer` whose grammar only allows:
  - the whole phrase,
  - each of its words alone,
  - `[unk]`.

  Any other speech comes out as `[unk]` instead of being forced onto the phrase. Saying only "purple" doesn't count as "purple umbrella".
- **Matching.** `TriggerPhrases.matches`: the final or partial result must contain the whole phrase, word for word and in order. Case and spaces are ignored, and `[unk]` around it is allowed. Partial results are checked so the alert doesn't wait for a pause.
- **Debounce.** After a match, `TriggerPhraseDetector` resets the recogniser (so the same utterance's final result can't match again) and ignores the phrase for **30 s**, like `SoundDetector`. The countdown then ignores everything while counting down and for 5 minutes after an alert.
- **On a match (39.4):** `AppContainer.onVoiceTriggerDetected()` calls the same `SoundAlertCountdown` as sounds. After 10 s the SOS goes through the offline outbox, exactly as for sounds. A sound and the phrase heard together start one countdown.
- **Privacy.**
  - Audio is held in memory one chunk at a time and zeroed when listening stops.
  - The recognised words are only compared, never kept.
  - Vosk's own logging is set to warnings only, and the app logs nothing about what it heard.
  - The phrase is read from the encrypted `PrivateSettingsStore`. Clearing it, or signing out (which forgets it in memory), turns phrase listening off.

## The model

- **Which:** `vosk-model-small-en-us-0.15` (41 MB zip, 71 MB unpacked, Apache 2.0), with `com.alphacephei:vosk-android:0.3.75`. The library pulls in JNA 5.18.1.
- **Not in git.** The `fetchVoskModel` task in `app/build.gradle.kts`:
  1. Downloads the zip once per machine to `~/.gradle/caches/weeklydeals-vosk/`, so it survives `clean`.
  2. Checks its SHA-256: `30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498`.
  3. Unpacks it to `app/build/generated/voskModel/assets/vosk-model-en/`, which every variant's assets include.

  Offline with no cached zip, the build fails and says where to put a hand-downloaded copy.
- **On the phone.** On the first phrase start, `VoskModelInstaller` copies the model from the APK to app-private `noBackupFilesDir/vosk-model-en/` (about 71 MB). Vosk can only read the model from files.
  - This replaces Vosk's `StorageService.unpack`, which uses the external files folder.
  - A `version` file (the zip's checksum) is written last. The copy is redone only for a new model, or when a copy was cut short.
  - The first start takes a few seconds; the status turns to "Listening" right away.
- **APK size.** The universal debug APK grows by about **83 MB**, to about 201 MB:
  - **Model: 42.5 MB.** It is stored compressed in the APK (71 MB unpacked). Vosk reads the copied files, not the asset, so it doesn't need `noCompress`.
  - **`libvosk.so`: 39.8 MB.** That is 9–10 MB for each of the 4 ABIs, stored uncompressed (AGP's default for native libraries).
  - **JNA: about 0.6 MB.** Its armeabi/mips/mips64 copies are excluded in `packaging`.

  A Play bundle, or `abiFilters "arm64-v8a"` for a phone-only build, would cut `libvosk.so` to 10 MB. That is left to the team.

## Settings (hidden app > Settings > Voice trigger phrase)

- **Listen for my phrase** switch, under the phrase field.
  - It can only be turned on with a valid saved phrase **and** the microphone permission (granted under Microphone access). Otherwise a hint says what's missing.
  - It can always be turned off.
- Before the switch is used, the page states the 39.1 safety conflict:
  - the "Deal finder is on" notification and Android's green microphone indicator are visible to anyone checking the phone,
  - listening all the time costs battery,
  - listening stays off after a restart.
- The old line "Saving a phrase does not turn on the microphone" now points to the switch.
- English and Spanish strings.

## Known limits and untested points

- **False triggers are untested on a real phone.** The grammar and the 30 s debounce are unit tested with a fake recogniser only. Before the demo, try it in a noisy room, with TV or music, and with people saying words close to the phrase. A false trigger is cancellable with **Not interested** within 10 s.
- **Misses are untested too:** distance, a phone in a pocket, accents.
- **English only.** A phrase in Spanish, or with a word the small model doesn't know (a name, say), is silently dropped from the grammar by Vosk and will never match. The Settings text says recognition is in English. Choose two or three common English words.
- **CPU and battery.** Unlike YAMNet, Vosk can't skip quiet audio: it must hear the stream continuously to stay in step, so it uses CPU all the time it listens. With sound alerts also on, both run on the same thread every half second. This has not been measured on a phone.
- **Memory.** The loaded model takes tens of MB of RAM while phrase listening is on. It is freed when phrase listening is turned off.
- **The same Android limits as 11.x apply:** start only from the visible app, no restart after reboot, and the indicator can't be hidden. See [sound-detection-spike.md](sound-detection-spike.md).

## Tests (`app/src/test/.../data/sound/`, `ui/settings/`)

- `TriggerPhrasesTest`: normalising, grammar building and escaping, reading Vosk's JSON, phrase matching, PCM conversion.
- `TriggerPhraseDetectorTest`: a match resets the recogniser; the 30 s debounce; reset clears it.
- `MicrophoneListenerTest`: one stream reaches both detectors; phrase-only and sound-only loops; the phrase starts the countdown once and sends one alert; a sound and the phrase together start one countdown; cancelling sends nothing.
- `VoskModelInstallerTest`: first copy, no copy for the same version, replacing an old version, redoing a copy cut short.
- `PhraseListeningUiTest`: the switch's enabled, checked and status states.
- `SoundListenerTest` and `EmergencySoundMonitorTest` (11.x) still pass on the shared loop.
