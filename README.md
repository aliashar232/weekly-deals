# Weekly Deals — D.E.A.L.S. UI prototype

Android UI implementation of the design document's four initial mockups: the grocery cover, Create Account, Login, and Your space dashboard. Built with Kotlin and Jetpack Compose for the team's design review.

## Open and run

1. Open this repository folder in Android Studio and let Gradle sync finish.
2. Select Android Studio's bundled JDK for Gradle. Install Android SDK 37 if Android Studio requests it.
3. Run the `app` configuration on an emulator or device running Android 12 / API 31 or later.

The project includes the Gradle wrapper. On Windows, `./gradlew.bat assembleDebug` builds a debug APK. Machine-specific SDK configuration belongs in ignored `local.properties`.

## Review the mockups

The app launches as **Weekly Deals**. Enter **`#482913`** in the grocery search field to open the prototype's private dashboard. Create Account and Login demonstrate form interactions locally. Quick Exit returns to the grocery cover.

Each screen has an Android Studio `@Preview`: open `CoverScreen.kt`, `AuthScreen.kt`, or `DashboardScreen.kt` and select **Split** or **Design**. After a local Create Account submission, the chosen PIN replaces the sample PIN for that running session; restarting restores the sample. Grocery product thumbnails are original vector illustrations rather than retailer photographs.

## Frontend handoff

The four screens receive UI state and action callbacks. `MainActivity.kt` currently supplies in-memory sample data and navigation. The backend developer can connect authentication and repositories through those callbacks without redesigning the screens. There are no Firebase projects, network clients, credentials, or databases configured in this branch.

Loading, error, empty, and success variants have named Android Studio previews. The running prototype demonstrates a short account submission delay, a retryable connection error using the fictional address `offline@example.com`, and success that waits for **Continue to Weekly Deals**. See [UI state handoff](docs/UI_STATE_HANDOFF.md) for review steps and integration contracts.

## Prototype scope

Account creation and login are local simulations. There is no authentication service, database, encryption, or backend. Saved-item choices are held only for the current session. The cover navigation is Home, Deals, Saved, and Settings; cart and add-to-cart controls are omitted for now. Settings provides account access and app information. The dashboard tiles are mockup demonstrations; the app does not send SOS alerts, share location, contact anyone, or provide operational emergency support. This prototype makes no safety guarantee and should use fictional information during review.

Dependencies match the Android tooling already installed for this workspace: Android Gradle Plugin 9.4.0, Gradle 9.7.1, Compose compiler plugin 2.2.10, Compose BOM 2026.02.01, and Android SDK 37. The application ID is `ca.weeklydeals.app`.
