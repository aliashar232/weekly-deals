# Stories 43, 44 and 50: manual testing

## Local backend setup

Use the local Firebase emulators for the demo. Both apps must use the same `demo-deals` backend with the acknowledgment callable and voice Storage rules loaded. The default build uses the team's live Firebase configuration.

Use two test devices/emulators connected to the same local backend. Prefer a separate test AVD so existing live accounts and local encrypted data remain separate. Do not clear the existing app's data to set up this demo.

From `functions` in PowerShell:

```powershell
npm.cmd run serve
```

This runs the development Auth, Firestore, Functions and Storage emulators for `demo-deals`. It also forwards their ports to connected Android devices. After starting another device, run `npm.cmd run android` again. Development emulator export data must remain uncommitted.

In another PowerShell window, from the project root:

```powershell
$env:JAVA_HOME = 'C:/Program Files/Android/Android Studio/jbr'
$env:FIREBASE_PROJECT_ID = 'demo-deals'
$env:FIREBASE_USE_EMULATOR = 'true'
$env:FIREBASE_EMULATOR_HOST = '127.0.0.1'
$env:FIREBASE_STORAGE_BUCKET = 'demo-deals.appspot.com'
./gradlew.bat :app:installDebug --no-configuration-cache
```

Select the intended device if multiple devices are connected. An ignored `local.properties` entry such as `firebase.useEmulator` takes precedence over environment variables; check for such overrides if a build still connects to the wrong backend. No local configuration file was changed by this implementation.

Use the existing account registration and invitation/acceptance flow to establish an accepted survivor/trusted pairing. Merely saving a phone contact is not pairing. Both devices must use the same Firebase project and emulator backend.

## Story 43: emergency information and explicit sharing

1. Unlock the survivor's hidden app and open the profile. Enter an emergency address and medical information. Leave their individual Share switches OFF and save.
2. On the paired trusted device, refresh shared information. Neither private field should appear.
3. Enable sharing for only the address and save while online. Refresh the trusted view: the address should appear, but medical information should remain absent.
4. Edit the shared address and save. Refresh the trusted view and confirm the update.
5. Enable medical sharing, save, and verify it appears. Turn either switch OFF, save successfully online, and verify the corresponding field disappears on refresh.
6. Reopen the survivor app and confirm the fields and sharing choices persist.

The profile's medical summary and Story 38's structured alert medical information are separate existing features; sharing one does not automatically share the other. Offline changes require a successful server sync before remote sharing can change. The trusted view requires server confirmation rather than showing potentially revoked cached profile information.

## Story 44: alert acknowledgments

1. With the accepted pairing active, trigger an alert using the existing survivor alert flow.
2. Open the alert on the trusted device and press the existing Acknowledge button.
3. Inside the survivor's unlocked hidden dashboard, open **Alert acknowledgments**. Confirm the contact and acknowledgment time appear.
4. Repeat acknowledgment and confirm the first acknowledgment time is retained. With a second paired recipient, confirm each recipient appears separately.
5. Confirm these details do not appear on the cover screen. Viewing an alert without pressing Acknowledge must not create a receipt.

The server supplies the time and authenticated account name, with a generic fallback. The survivor's UI prefers their saved contact name by paired UID; private contact aliases are not uploaded automatically. Unpaired users, nonrecipients and inactive alerts cannot create acknowledgments. An unavailable callable produces an error rather than a successful acknowledgment.

## Story 50: encrypted voice messages

1. Open a paired conversation on the survivor device. Tap Record and allow microphone permission. Confirm a running timer, then Stop. Recording is capped at two minutes.
2. Preview with Play/Pause, then Cancel. Confirm no message was sent. Repeat and Send.
3. Observe the upload/pending state. The app only marks the message sent after the existing Firestore confirmation; an upload alone is not delivery confirmation.
4. On the paired trusted device, open the same conversation. Play/Pause the voice message, inspect its duration, and seek with the progress slider. Send a voice reply and verify it on the survivor device.
5. Deny microphone permission and verify recording fails gracefully. Reenable permission and retry. Leaving the private screen or backgrounding the app stops/discards an unfinished recording and closes playback.
6. Disconnect networking before sending. Confirm an error and a failed/retryable message, rather than a successful delivery. Reconnect and use Retry. Verify the original message is sent without creating a duplicate. Repeat after restarting the app.
7. Archive a conversation containing audio. Confirm audio can be reviewed, but the archive has no recording or sending controls. Confirm existing text messaging and dictation still work.
8. In the local Firebase emulator, inspect `voiceNotes`: objects are encrypted binary packets, not playable M4A files. Unrelated accounts and nonmember admins must be denied access. Removing membership must revoke remote access.

Recordings and previews use memory-backed descriptors, not plaintext cache files. Pending retry files contain ciphertext in no-backup app storage; keys and voice references travel within the existing encrypted message body and encrypted local database. The app does not request or share a download URL. An authorized recipient may retain information already received; removing membership prevents further remote access.

## Expiry and cloud erasure

Use the local backend to send a voice note with a disappearing-message timer. After expiry, run the expiry sweep and check that the Firestore message and the encrypted Storage object are gone. An audio object that is already missing does not prevent message deletion.

Use a disposable survivor account to test Erase my data. The conversation and its audio are removed together. If audio cleanup fails, the call fails and the conversation stays closed to new messages and uploads while awaiting a retry. The retry can remove any remaining objects before deleting the conversation.
