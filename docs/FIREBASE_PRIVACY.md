# Firebase privacy and data flow (#136)

What leaves the phone, where it goes, and what is never collected. The diagram is
[`firebase-data-flow.png`](firebase-data-flow.png). Everything here was checked against the code on
`overnight/nov26`. The one item still marked **to confirm** needs a Firebase console check.

## Where data is stored

| Service | Location | Source |
|---|---|---|
| Cloud Functions (all callables and triggers) | `northamerica-northeast1` (Montreal) | `functions/src/index.ts` `setGlobalOptions`; the app calls the same region in `FirebaseSetup.kt` |
| Cloud Storage (encrypted shared documents, voice notes) | `northamerica-northeast1` (Montreal) | bucket `com-example-myfirstapp-fb6da.firebasestorage.app`, recorded in `README.md` and `functions/README.md` |
| Cloud Firestore `(default)` database | **To confirm:** expected `northamerica-northeast1` | The location is fixed when the database is created and is not stored in the repo. Check it in the Firebase console (Firestore → Database → Location) or with `firebase firestore:databases:get "(default)" --project com-example-myfirstapp-fb6da` |
| Firebase Authentication | Google-managed global service | Email/password accounts. Test accounts use fictional `example.test` addresses |

## What is not collected

- **No Google Analytics for Firebase and no Crashlytics.** Neither `firebase-analytics` nor
  `firebase-crashlytics` is a dependency in `app/build.gradle.kts` or `gradle/libs.versions.toml`.
  The Google Services Gradle plugin isn't applied either: Firebase starts from `firebase.properties`
  in `FirebaseSetup.kt`. No Performance Monitoring, Remote Config or App Check SDK is present either.
- **No plaintext disk cache of cloud data.** Firestore runs with a memory-only cache. Offline data is
  in the SQLCipher database (`FirebaseSetup.kt`, design doc 3.3.3.e).
- **Push notifications** (FCM, `firebase-messaging`) are only switched on when a sender ID is
  configured, and never against the emulator. Message previews are not placed in notification
  payloads: a push carries only a type word, and the app shows cover text such as "New deal found!" (`functions/src/notificationPayloads.ts`). FCM creates a Firebase Installation ID so it
  can deliver pushes. Delivery-metrics export to BigQuery is left at its default, which is off.

## What stays on the phone

- Notes, incidents, the evidence export, check-in timer notes and medical info are encrypted
  locally (SQLCipher, Tink and Android Keystore). They are only uploaded when the person
  explicitly shares one.
- Voice and sound detection (Vosk, MediaPipe) runs on the device. Audio is not uploaded for
  recognition.
- The PIN, duress code and pairing secrets never leave the device in plain text.

## What goes to Firebase, and who can read it

All access goes through Security Rules (`firebase/firestore.rules`, `firebase/storage.rules`) or
authenticated Cloud Functions. Anything not listed in the rules is denied.

- **Accounts and roles:** `users`, `userStatus`, `staffProfiles`. Roles are set by Cloud Functions,
  never by the client.
- **Trusted contacts:** `invites`, `pairings`, `conversations` (end-to-end-encrypted message bodies;
  shared journal entries), `sharedProfiles`. Only the paired people can read them.
- **Safety:** `alerts`, `liveLocations`, `presence`. Written only through Cloud Functions, and sent
  to the survivor's own trusted contacts. Escalation follows the survivor's chosen order (#45).
- **Support:** `supportCases`, `supportCaseNumbers`, `caseLinks`, `sharedDocs`. These are visible to
  the assigned support staff; shared document files in Storage are encrypted before upload.
- **Planned (#127):** `intakes/{id}` for the check-in answers, tier and safe-contact preference.
  The owner can create it and change only the safe contact. Staff read it and update its status.
- **Public cover content:** `deals`, `shoppingCatalog`, `resources`, `config`. These contain no
  personal data.
- **Abuse limits:** `assistantQuota` and `talkQuota`. Each holds a daily count per SHA-256 hash of
  the account ID, and no text. Clients can't read these collections.
- **Erasure:** `eraseMyCloudData` deletes the account's cloud data. `auditLog` records admin
  actions without message content.

## Third-party services

| Service | Reached from | What is sent | Notes |
|---|---|---|---|
| Groq (`api.groq.com`), "Talk it through" | the `talkItThrough` Cloud Function (#135) | The last 6 chat turns only, with no account ID | The key is a Functions secret, not in the APK. Identifying details are blocked on the phone and again on the server. Nothing is logged or stored |
| Google Gemini, app and shopping help | the `askAssistant` Cloud Function | A fixed help topic or a shopping question | Free tier, no tools or grounding. Nothing is logged or stored |
| Open-Meteo (`api.open-meteo.com`) | the phone, for the cover weather | The city name typed in, then that city's coordinates | No key, and no device location |
| OpenStreetMap Overpass / Google Places (optional) | the phone, for nearby services | Location rounded to about 100 m | Places only runs with a restricted key (see `docs/saad/48.1-cloud-safeguards.md`) |
| Amazon.ca / Instacart | an in-app browser, for the shopping cover | Only what the person enters on those sites | These are part of the disguise; no safety data goes to them |

## Limits we state honestly

This is a course prototype. It makes no safety guarantee, doesn't contact emergency services, and
should only be demonstrated with fictional data. Assistant replies are AI-generated and may be
wrong.
