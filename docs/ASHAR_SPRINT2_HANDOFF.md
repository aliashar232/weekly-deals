# Ashar Sprint 2 frontend handoff

Source: `F26_B2_tracker.xlsx`, `Sprint 2 Taskboard`, Owner = Ashar. These are the 13 assigned task rows, rather than all tasks in their parent stories.

| Task | App entry point / implementation | Remaining dependency outside this frontend task |
| --- | --- | --- |
| 11.4 | Settings → Microphone access: permission on tap, denied/revoked states, Android Settings link, clear local/background-use explanation | Sound classifier and foreground monitoring service: 11.1–11.2 |
| 36.3 | Cover window clears `FLAG_SECURE`; native screenshots and recordings show the cover, including after Quick Exit | Verified on API 36 |
| 36.4 | Private windows keep `FLAG_SECURE`; native screenshots and recording frames redact the private surface | Native capture verified on API 36; casting still requires a physical Android device and receiver |
| 13.1 | Settings → Erase my data: current PIN + explicit confirmation; invokes existing local eraser, signs out and returns to cover; failed cleanup can be retried | Cloud deletion: 13.3 (since added: the erase now calls `eraseMyCloudData` first and the confirmation describes what is deleted online and kept) |
| 15.1 | Active sound-alert countdown shows a large Cancel button in the private space, wired to the existing countdown service | Sound/voice detectors and server false-alarm acknowledgement are separate tasks |
| 16.4 | Home → App help: chat UI with suggested questions, loading/error/retry; offline feature guide and injectable provider | Hosted help endpoint/content selection: 16.1–16.3 |
| 17.2 | Settings → Login history reads recent successful/failed PIN attempts from the encrypted store | None; recording was implemented by 17.1 |
| 18.1 | Messages → timer: Off, 1 hour, 24 hours, 7 days. Expiry is encrypted with the body, persisted locally and respected on listener replays | Removing cloud ciphertext: 18.2. Old app versions must update to understand expiring payloads |
| 19.1 | Hidden/auth screens and their presentation messages use Android string resources and typed `UiText` | Additional translations: 19.2 |
| 19.3 | Settings → Language: phone language, English, Spanish. Locale override is limited to the private subtree; cover retains the phone locale | Spanish currently covers settings; other screens fall back to English pending 19.2 |
| 39.2 | Settings → Voice trigger phrase: choose/save/clear 2–40 letters/spaces; device-only encrypted settings file | On-device detector and alert trigger: 39.1, 39.3–39.4 |
| 44.2 | Trusted dashboard → selected person's alerts: Acknowledge action, busy/error/unavailable/success UI and callback contract | Server acknowledgement endpoint: 44.1. The app reports unavailable and never fakes success |
| 46.3 | Home → Emergency wallet: CAD sandbox balance, test amount validation, history, loading/error/empty states | Payment option and private Firestore persistence: 46.1–46.2. No real funds or payment API are used |

## Integration notes

- `PrivateSettingsStore.state` exposes the saved trigger phrase and selected private language. Its file and Android Keystore alias are included in local data erasure.
- `AppContainer.soundAlertState` and `cancelSoundAlert()` drive the countdown UI. No microphone recording starts merely because permission is granted.
- `FirebaseTrustedAlertSource` reads only alerts addressed to the signed-in trusted contact. Supply its acknowledgement callback when the server endpoint is available.
- `HelpReplyProvider` can replace the offline app guide without changing the help screen.
- `WalletGateway` can replace the sandbox implementation. The temporary sandbox is scoped to the private session and is discarded on exit, so accounts do not share balances.
- Disappearing payloads use a versioned encrypted envelope. Non-expiring legacy text remains readable. The receiver rejects expired payloads before saving them, including after a server replay.
- The cloud TTL task must also pass a server-visible expiry timestamp through the authenticated outbox transport and rules. Firestore cannot read the expiry inside the encrypted body, and this frontend implementation does not delete cloud ciphertext.

## Verification

Completed: **545 unit tests across 77 suites**, with zero failures/errors/skips. Both the debug APK and native test APK build successfully. Five of these tests cover a fixed PIN-unlock race: backgrounding invalidates pending requests, and a stale/cancelled database opening closes the store before it can reopen the private screen.

The separate `codex_sprint2_api36` device runs the Google APIs x86_64 API 36 image, revision 7. The final direct native run completed in 85.779 seconds: **3 tests passed, 0 failed, 0 skipped**:

1. Native screen recording: visible cover baseline, redacted private app surface, visible cover after Quick Exit.
2. Native screenshot: visible cover, redacted private surface, visible cover after Quick Exit.
3. Private UI: add CAD 12.50 in the sandbox wallet, navigate to App help, receive the local pairing explanation, then Quick Exit.

The native tests use an isolated `ComponentActivity` fixture with the production `WeeklyDealsApp` UI and a fictional PIN. They exercise the actual Android window flag and compositor, but do not validate live Firebase or the real activity's entire lifecycle. The actual `MainActivity` also passed a separate cold-launch/cover visual smoke check.

The API 37.2 attempts and API 36's initial startup were blocked by Android system ANRs; those attempts are not counted as passes. The successful run followed completed first-boot setup and package precompilation, using host graphics with Vulkan disabled, 3 GB RAM, two cores and animations off. Google Play services were temporarily disabled on this isolated test device to reduce startup load, then restored afterward. The test device was stopped; the approved SDK image and separate AVD remain installed. Existing virtual-device data was not erased.

Task 36.3's cover capture checks are verified. Task 36.4's screenshot/recording checks are verified; leave its physical casting demonstration unchecked until the receiver check below is observed. The tracker workbook has not been edited.

Run the unit suite and build both APKs with Android Studio's JDK:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
```

The privacy instrumentation class uses an isolated fictional PIN fixture. It must never delete the installed application's real database, PIN, account, or settings. Native screenshots and recording frames are checked without clearing `FLAG_SECURE`. An unsupported screen-recording encoder is reported as a skipped check rather than a pass.

```powershell
.\gradlew.bat '-Pandroid.testInstrumentationRunnerArguments.class=ca.weeklydeals.app.ScreenPrivacyTest' :app:connectedDebugAndroidTest
```

Check that the device report contains executed tests. A previous API 37.2 Gradle connected task returned a successful empty report (zero tests), which is not verification. The successful API 36 run used the direct runner after building/installing the two APKs:

```powershell
$sprintAdb = 'C:\Users\Ashar\AppData\Local\Android\Sdk\platform-tools\adb.exe'
& $sprintAdb -s emulator-5554 install -r -t .\app\build\outputs\apk\debug\app-debug.apk
& $sprintAdb -s emulator-5554 install -r -t .\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
& $sprintAdb -s emulator-5554 shell am instrument -w -r -e class ca.weeklydeals.app.ScreenPrivacyTest ca.weeklydeals.app.test/androidx.test.runner.AndroidJUnitRunner
```

The current direct run discovers five tests, including two PIN-submit regressions added on November 3. Report each outcome; the earlier API 36 run above covered the original three tests. Replace the SDK path and device serial for another laptop. On this laptop the final output is saved outside the repository at `C:\Users\Ashar\.codex\visualizations\2026\09\30\01a0f0eb-e87b-78a0-8f42-250181e1b23c\sprint2-api36-native-final.txt`. A native recording is copied through the shell's binary output into an app-owned fixture file before decoding; temporary files are removed afterward.

## PIN retry correction — November 3, 2026

A second Search/IME submission could cancel an accepted PIN while the private store was opening: the PIN field had already been cleared, so the second submission became an empty grocery search and invalidated the first request. Duplicate empty submissions are now ignored while that PIN request is pending. Editing the search, changing tabs, opening the account screen or backgrounding still invalidates a stale request.

- The duplicate-submit regression failed against the original behavior and passed with the fix.
- The separate edit-during-unlock regression passed: the store closes and the cover stays visible.
- Focused unit verification passed: 22 PIN gate tests, 5 unlock-operation tests and 11 database migration tests (38 total).
- The full five-test native class on the current API 37 emulator reported 3 passes, 1 skipped recording check and 1 failed cover-screenshot check. A separate capture of the actual public cover was also entirely black despite no secure window flag. These capture results are not counted as privacy verification; the earlier API 36 results are historical and remain separate.
- The app was updated in place on the connected emulator. The existing PIN and user records were not reset.

## Physical casting demonstration

1. Install the app on a physical Android phone and open the Weekly Deals cover.
2. Connect the phone to a casting receiver, start Android's screen mirroring, and confirm the cover is visible on the receiver.
3. Use a test account and its own privacy PIN to open the private dashboard. Confirm the receiver blanks or blocks the private app surface while the phone still shows the private UI.
4. Tap Quick Exit. Confirm the receiver shows the Weekly Deals cover again, then stop casting.

Do not mark the casting demonstration complete until these results are observed on the actual receiver. No paid API or new API key was added for this work.
