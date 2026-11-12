# Weekly Deals — D.E.A.L.S. UI prototype

Android UI implementation of the design document's four initial mockups: the grocery cover, Create Account, Login, and Your space dashboard. Built with Kotlin and Jetpack Compose for the team's design review.

## Open and run

1. Open this repository folder in Android Studio and let Gradle sync finish.
2. Select Android Studio's bundled JDK for Gradle. Install Android SDK 37 if Android Studio requests it.
3. Run the `app` configuration on an emulator or device running Android 12 / API 31 or later.

The project includes the Gradle wrapper. On Windows, `./gradlew.bat assembleDebug` builds a debug APK. Machine-specific SDK configuration belongs in ignored `local.properties`.

## Review the mockups

The app launches as **Weekly Deals**. A `#` followed by six digits typed into the grocery search field is tried as the Privacy PIN; anything else is an ordinary grocery search. The PIN is created by Create Account and wrapped by `data/crypto/KeyManager.kt`, so **there is no sample PIN any more** — until an account exists, every `#xxxxxx` behaves like a bad promo code. Create Account and Login use the configured Firebase project (live by default, or local emulators when enabled). Quick Exit returns to the grocery cover and closes the encrypted database. A survivor can also set an **emergency alert code** in the real app's Settings (backlog #12): typed the same way, it queues an SOS through the outbox without opening the app, and the cover just shows "No deals found". It is stored only as a salted hash encrypted under a Keystore key (`data/crypto/AlertCode.kt`).

Each screen has an Android Studio `@Preview`: open `CoverScreen.kt`, `AuthScreen.kt`, or `DashboardScreen.kt` and select **Split** or **Design**. The Privacy PIN is never written in plaintext: it unwraps a random 32-byte SQLCipher key held in `noBackupFilesDir/gate.bin`. Grocery product thumbnails are original vector illustrations rather than retailer photographs.

### Trusted people and support staff

These accounts skip the grocery cover and the PIN (design doc 3.2.4):

- **Trusted person:** choose **Trusted contact** during Create Account and enter the survivor's 20-character code from a contact card under Trusted contacts. The account role, one-time invite redemption, pairing, and encrypted conversation are created together in a Firestore batch, so no Cloud Function is needed. Trusted accounts do not set a survivor Privacy PIN. After sign-up, **People you support** shows each paired survivor, their last-active time (only if the survivor enabled sharing, which is off by default), the profile fields they chose to share, and an encrypted chat.
- **Support staff (admin):** after login the app opens the **Support inbox**: anonymous cases by case number (or the name the survivor chose to give), with replies in the same thread. Admin accounts are made with `functions/scripts/bootstrapAdmin.ts` or `setAdminRole`.
- **Survivor:** the **Support** tile sends messages to staff. Anonymous is on by default; turning it off asks for the name to show for that case.

## Local data

The survivor's private store is `data/local/`: Room entities and DAOs in one SQLCipher-encrypted `deals.db`, opened only between `AppContainer.unlock` and `AppContainer.lock`. Notes and attached photo bytes stay inside this encrypted database. `app/schemas/` holds the exported schema so every schema change is reviewable. Repositories in `data/repository/` sit between the DAOs and the UI, plus a Tink keyset for documents, stored in its own `DocumentKeysetEntity` table inside the same encrypted database, with encrypted document files written to `filesDir/docs/`.

`data/outbox/` is a second, separate SQLCipher database holding unsent SOS alerts and chat messages (backlog 22.3). `OutboxQueue` adds them, and `OutboxWorker` drains them through `CloudOutboxSender` whenever there is a connection, even after Exit. Each item's client ID is its idempotency key (the `clientAlertId`, or the Firestore message ID), so retries never duplicate; failures back off from 30 s to 1 h. Messages are written straight to Firestore. SOS alerts call the `sendDistressAlert` function, which is deployed on the team project; against a project without Functions deployed they keep retrying (use the Firebase emulator).

On JVM unit tests the key is wrapped by an injected software AES key (`WrapKeyProvider`) rather than the AndroidKeyStore. Reading the real encrypted bytes off disk needs the native SQLCipher library, so `SqlCipherFileTest` is an instrumented test: it needs a device or emulator and `./gradlew.bat connectedDebugAndroidTest`.

Robolectric resolves its `android-all` runtime jars as URLs and cannot read a cache path containing a space, which on Windows includes most home directories. `app/build.gradle.kts` therefore points Robolectric's Maven cache at `C:\robolectric-cache` on Windows, where it downloads the jars on first use; pass `-ProbolectricCache=<dir>` to put them elsewhere. Nothing else about Robolectric is configured here, so macOS and Linux use the default cache.

`KeyManager.setUpPin` never replaces an existing PIN. Create Account is reachable from the cover app, so rewrapping the database key on a second sign-up would make the survivor's stored data permanently unreadable. Changing the PIN (#42) rewraps the same key after checking the current PIN; a forgotten PIN can only be reset by the account that set it, which erases the PIN-protected data.

## Frontend handoff

The screens receive UI state and action callbacks. The cover loads deals from Firestore, keeps a small local cache, and falls back to bundled sample deals when the network and cache are unavailable. Create Account and Login are connected to Firebase Authentication through `AuthViewModel`.

## Backend

The app uses Firebase Authentication and Cloud Firestore directly, plus Cloud Functions for SOS alerts, live location, support cases, admin operations and data erasure. Public deal documents are readable without signing in; clients cannot write them. Security Rules and emulator tests are in `firebase/` and `functions/`. See [functions/README.md](functions/README.md) for the Cloud Functions code.

The app's auth data layer is in `data/auth/` (`AuthManager`, `AuthRepository`), wired in `core/AppContainer.kt`. Account roles are stored in `users/{uid}` in Firestore; account creation, trusted-contact invites, pairings, encrypted messages, and selected profile sharing do not call Cloud Functions. Shared Firebase client settings live in the tracked root `firebase.properties`, so teammates can run the app against the same project after pulling the branch. Machine-specific `local.properties` values and environment variables override the shared settings. The Firebase API key in this file is an Android client identifier; never put service-account credentials or other admin secrets in it.

- **Debug builds** use the shared Firebase project by default. To use local Firebase emulators instead, set `firebase.useEmulator=true` in the ignored `local.properties`; then connect through `127.0.0.1` on the device, forwarded to your computer with `adb reverse`. Android 17 blocks apps from reaching LAN addresses such as `10.0.2.2` without a permission, but not loopback. To try it:
  1. Start the Android emulator first.
  2. In `functions/`, run `npm run serve` and leave it running. It forwards the ports to the emulator (`adb reverse`) and opens the emulator dashboard at http://127.0.0.1:4000. If the emulator restarts, or Android Studio restarts adb, run `npm run android` in another terminal to forward the ports again.
  3. Run the app from Android Studio. Accounts you create appear on the dashboard and disappear when the emulators stop.
- **A real Firebase project** is configured in the shared root `firebase.properties`. In CI, use `FIREBASE_PROJECT_ID`, `FIREBASE_API_KEY` and `FIREBASE_APP_ID` instead. To point a debug build at a different project or override emulator mode, set the matching values in ignored `local.properties` or environment variables.

  ```properties
  firebase.projectId=...
  firebase.apiKey=...
  firebase.appId=...
  ```

  For a real Firebase project, enable Email/Password sign-in and create its Firestore database in the Firebase console before using the app. To publish the backend, run `firebase deploy --only functions,firestore:rules,firestore:indexes,storage --project <project-id>` from the repository root. Functions need a project on the Blaze (pay-as-you-go) plan; on the free Spark plan, deploy only `firestore:rules,firestore:indexes`, and SOS alerts then stay queued. Without Firebase settings, release builds treat accounts as unavailable and the cover app still works.

Android unit tests: `./gradlew.bat :app:testDebugUnitTest`.

Loading, error, empty, and success variants have named Android Studio previews. The running prototype demonstrates a short account submission delay, a retryable connection error using the fictional address `offline@example.com`, and success that waits for **Continue to Weekly Deals**. See [UI state handoff](docs/UI_STATE_HANDOFF.md) for review steps and integration contracts.

## Prototype scope

The team Firebase project is on the Blaze plan, with the Cloud Functions in `functions/` and the Firestore rules and indexes deployed. Cloud Storage holds encrypted shared documents in the bucket `com-example-myfirstapp-fb6da.firebasestorage.app` (`northamerica-northeast1`), set as `firebase.storageBucket` in `firebase.properties`. Local documents remain encrypted on the device and are not uploaded. Saved-item choices are held only for the current session. The cover navigation is Home, Deals, Saved, and Settings; cart and add-to-cart controls are omitted for now. Settings provides account access and app information. SOS alerts and live location go through Cloud Functions to the survivor's paired trusted contacts only, as an in-app alert (plus a push notification when the build has a `firebase.senderId`). The app does not send SMS, does not contact emergency services, and provides no operational emergency support. This prototype makes no safety guarantee and should use fictional information during review.

Dependencies match the Android tooling already installed for this workspace: Android Gradle Plugin 9.4.0, Gradle 9.7.1, Compose compiler plugin 2.2.10, Compose BOM 2026.02.01, and Android SDK 37. The application ID is `ca.weeklydeals.app`.
