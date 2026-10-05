# Weekly Deals — D.E.A.L.S. UI prototype

Android UI implementation of the design document's four initial mockups: the grocery cover, Create Account, Login, and Your space dashboard. Built with Kotlin and Jetpack Compose for the team's design review.

## Open and run

1. Open this repository folder in Android Studio and let Gradle sync finish.
2. Select Android Studio's bundled JDK for Gradle. Install Android SDK 37 if Android Studio requests it.
3. Run the `app` configuration on an emulator or device running Android 12 / API 31 or later.

The project includes the Gradle wrapper. On Windows, `./gradlew.bat assembleDebug` builds a debug APK. Machine-specific SDK configuration belongs in ignored `local.properties`.

## Review the mockups

The app launches as **Weekly Deals**. Enter **`#482913`** in the grocery search field to open the prototype's private dashboard. Create Account and Login use real accounts on the local Firebase emulators (see Backend below). Quick Exit returns to the grocery cover.

Each screen has an Android Studio `@Preview`: open `CoverScreen.kt`, `AuthScreen.kt`, or `DashboardScreen.kt` and select **Split** or **Design**. After Create Account succeeds, the chosen PIN replaces the sample PIN for that running session; restarting restores the sample. The PIN is never saved or sent anywhere. Grocery product thumbnails are original vector illustrations rather than retailer photographs.

## Frontend handoff

The four screens receive UI state and action callbacks. `MainActivity.kt` currently supplies in-memory sample data and navigation. Create Account and Login are connected to Firebase Authentication through `AuthViewModel`.

## Backend

Cloud Functions, Security Rules and their emulator tests are in `functions/` and `firebase/`. See [functions/README.md](functions/README.md).

The app's auth data layer is in `data/auth/` (`AuthManager`, `AuthRepository`), wired in `core/AppContainer.kt`. There's no committed `google-services.json`:

- **Debug builds** connect to the local Firebase emulators through `127.0.0.1` on the device, forwarded to your computer with `adb reverse`. Android 17 blocks apps from reaching LAN addresses such as `10.0.2.2` without a permission, but not loopback. To try it:
  1. Start the Android emulator first.
  2. In `functions/`, run `npm run serve` and leave it running. It forwards the ports to the emulator (`adb reverse`) and opens the emulator dashboard at http://127.0.0.1:4000. If the emulator restarts, or Android Studio restarts adb, run `npm run android` in another terminal to forward the ports again.
  3. Run the app from Android Studio. Accounts you create appear on the dashboard and disappear when the emulators stop.
- **A real Firebase project** is configured in the ignored `local.properties`, or in CI with `FIREBASE_PROJECT_ID`, `FIREBASE_API_KEY` and `FIREBASE_APP_ID`. To point a debug build at it, also set `firebase.useEmulator=false`.

  ```properties
  firebase.projectId=...
  firebase.apiKey=...
  firebase.appId=...
  ```

  Without these settings, release builds treat accounts as unavailable and the cover app still works.

Android unit tests: `./gradlew.bat :app:testDebugUnitTest`.

## Prototype scope

Accounts use Firebase Authentication and the role functions in `functions/`; there is no encrypted local storage yet. Saved-item choices are held only for the current session. The cover navigation is Home, Deals, Saved, and Settings; cart and add-to-cart controls are omitted for now. Settings provides account access and app information. The dashboard tiles are mockup demonstrations; the app does not send SOS alerts, share location, contact anyone, or provide operational emergency support. This prototype makes no safety guarantee and should use fictional information during review.

Dependencies match the Android tooling already installed for this workspace: Android Gradle Plugin 9.4.0, Gradle 9.7.1, Compose compiler plugin 2.2.10, Compose BOM 2026.02.01, and Android SDK 37. The application ID is `ca.weeklydeals.app`.
