# Weekly Deals — D.E.A.L.S. UI prototype

Android UI implementation of the design document's four initial mockups: the grocery cover, Create Account, Login, and Your space dashboard. Built with Kotlin and Jetpack Compose for the team's design review.

## Open and run

1. Open this repository folder in Android Studio and let Gradle sync finish.
2. Select Android Studio's bundled JDK for Gradle. Install Android SDK 37 if Android Studio requests it.
3. Run the `app` configuration on an emulator or device running Android 12 / API 31 or later.

The project includes the Gradle wrapper. On Windows, `./gradlew.bat assembleDebug` builds a debug APK. Machine-specific SDK configuration belongs in ignored `local.properties`.

## Review the mockups

The app launches as **Weekly Deals**. A `#` followed by six digits typed into the grocery search field is tried as the Privacy PIN; anything else is an ordinary grocery search. The PIN is created by Create Account and wrapped by `data/crypto/KeyManager.kt`, so **there is no sample PIN any more** — until an account exists, every `#xxxxxx` behaves like a bad promo code. Create Account and Login use real accounts on the local Firebase emulators (see Backend below). Quick Exit returns to the grocery cover and closes the encrypted database.

Each screen has an Android Studio `@Preview`: open `CoverScreen.kt`, `AuthScreen.kt`, or `DashboardScreen.kt` and select **Split** or **Design**. The Privacy PIN is never written in plaintext: it unwraps a random 32-byte SQLCipher key held in `noBackupFilesDir/gate.bin`. Grocery product thumbnails are original vector illustrations rather than retailer photographs.

### Trusted people and support staff

These accounts skip the grocery cover and the PIN (design doc 3.2.4):

- **Trusted person:** on Create Account, open **Have an invite code?** and enter the 8-character code a survivor made from a contact card under Trusted contacts. The account becomes a trusted account, is paired with that survivor in the same step, and asks for no PIN. After login it opens **People you support**: each paired survivor with their last-active time (only if the survivor turned on **Let paired trusted people see when I was last active**, which is off by default), the profile fields they chose to share, and an encrypted chat. Its messages are kept in a separate encrypted `trusted.db`, whose key is wrapped by the Android Keystore alone.
- **Support staff (admin):** after login the app opens the **Support inbox**: anonymous cases by case number (or the name the survivor chose to give), with replies in the same thread. Admin accounts are made with `functions/scripts/bootstrapAdmin.ts` or `setAdminRole`.
- **Survivor:** the **Support** tile sends messages to staff. Anonymous is on by default; turning it off asks for the name to show for that case.

## Local data

The survivor's private store is `data/local/`: ten Room entities with their DAOs in one SQLCipher-encrypted `deals.db`, opened only between `AppContainer.unlock` and `AppContainer.lock`. `app/schemas/` holds the exported schema so every schema change is reviewable. Six repositories in `data/repository/` sit between the DAOs and the UI, plus a Tink keyset for documents, stored in its own `DocumentKeysetEntity` table inside the same encrypted database, with the encrypted files written to `filesDir/docs/`.

`data/outbox/` is a second, separate SQLCipher database holding unsent SOS alerts and messages, drained by `OutboxWorker` on a `CONNECTED` constraint. Its sender is `NoopRetrySender`, which always retries: delivering an alert needs Cloud Functions that are not built yet.

On JVM unit tests the key is wrapped by an injected software AES key (`WrapKeyProvider`) rather than the AndroidKeyStore. Reading the real encrypted bytes off disk needs the native SQLCipher library, so `SqlCipherFileTest` is an instrumented test: it needs a device or emulator and `./gradlew.bat connectedDebugAndroidTest`.

Robolectric resolves its `android-all` runtime jars as URLs and cannot read a cache path containing a space, which on Windows includes most home directories. `app/build.gradle.kts` therefore points Robolectric's Maven cache at `C:\robolectric-cache` on Windows, where it downloads the jars on first use; pass `-ProbolectricCache=<dir>` to put them elsewhere. Nothing else about Robolectric is configured here, so macOS and Linux use the default cache.

`KeyManager.setUpPin` never replaces an existing PIN. Create Account is reachable from the cover app, so rewrapping the database key on a second sign-up would make the survivor's stored data permanently unreadable; changing an existing PIN is a separate story, and wiping data belongs to Data Erase (#13).

## Frontend handoff

The four screens receive UI state and action callbacks. `MainActivity.kt` currently supplies in-memory sample data and navigation. Create Account and Login are connected to Firebase Authentication through `AuthViewModel`.

## Backend

Cloud Functions, Security Rules and their emulator tests are in `functions/` and `firebase/`. See [functions/README.md](functions/README.md).

The app's auth data layer is in `data/auth/` (`AuthManager`, `AuthRepository`), wired in `core/AppContainer.kt`. There's no committed `google-services.json`:

- **Debug builds** connect to the local Firebase emulators through `127.0.0.1` on the device, forwarded to your computer with `adb reverse`. Android 17 blocks apps from reaching LAN addresses such as `10.0.2.2` without a permission, but not loopback. To try it:
  1. Start the Android emulator first.
  2. In `functions/`, run `npm run serve` and leave it running. It forwards the ports to the emulator (`adb reverse`) and opens the emulator dashboard at http://127.0.0.1:4000. If the emulator restarts, or Android Studio restarts adb, run `npm run android` in another terminal to forward the ports again.
  3. Run the app from Android Studio. Accounts you create appear on the dashboard and disappear when the emulators stop.
- **A real Firebase project** is configured in the ignored `local.properties`, or in CI with `FIREBASE_PROJECT_ID`, `FIREBASE_API_KEY`, `FIREBASE_APP_ID` and `FIREBASE_SENDER_ID`. To point a debug build at it, also set `firebase.useEmulator=false`.

  ```properties
  firebase.projectId=...
  firebase.apiKey=...
  firebase.appId=...
  firebase.senderId=...
  ```

  Without these settings, release builds treat accounts as unavailable and the cover app still works. `firebase.senderId` is the project number (Project settings → General); without it, or against the emulators, push notifications are off because the emulator suite cannot deliver them. See [Notifications demo](docs/NOTIFICATIONS_DEMO.md).

Android unit tests: `./gradlew.bat :app:testDebugUnitTest`.

Loading, error, empty, and success variants have named Android Studio previews. The running prototype demonstrates a short account submission delay, a retryable connection error using the fictional address `offline@example.com`, and success that waits for **Continue to Weekly Deals**. See [UI state handoff](docs/UI_STATE_HANDOFF.md) for review steps and integration contracts.

## Prototype scope

Accounts use Firebase Authentication and the role functions in `functions/`. Local data is encrypted at rest with SQLCipher, but nothing is synced to the cloud yet: Firestore collections, Security Rules and their emulator tests exist (`firebase/firestore.rules`, `firebase/storage.rules`), and alert delivery, pairing and support need Cloud Functions that are not written. Saved-item choices are held only for the current session. The cover navigation is Home, Deals, Saved, and Settings; cart and add-to-cart controls are omitted for now. Settings provides account access and app information. The dashboard tiles are mockup demonstrations; the app does not send SOS alerts, share location, contact anyone, or provide operational emergency support. This prototype makes no safety guarantee and should use fictional information during review.

Dependencies match the Android tooling already installed for this workspace: Android Gradle Plugin 9.4.0, Gradle 9.7.1, Compose compiler plugin 2.2.10, Compose BOM 2026.02.01, and Android SDK 37. The application ID is `ca.weeklydeals.app`.
