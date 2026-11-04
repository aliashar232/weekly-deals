# Saad's Sprint 1 work: shared contracts and file ownership

This covers backlog stories 3 (Location) and 35 (Admin Dashboard), plus the contacts SOS fix. Every builder works against the contracts below. Change a contract only through the lead.

## Android contracts (Kotlin, package `ca.weeklydeals.app`)

| Contract | File | Notes |
|---|---|---|
| `LocationReading(latitude, longitude, accuracyMeters, recordedAt)` | `data/location/LocationReading.kt` | Coordinates are never logged. |
| `LocationRepository` with `refresh(): LocationResult`, `lastKnown()` and `observeLastKnown()` | `data/location/LocationRepository.kt` | `LocationResult` is `Success`, `PermissionMissing` or `Unavailable`. The repository exists only while the app is unlocked. |
| `LocationModule.create(context, db)` | `data/location/LocationModule.kt` | Called by `AppContainer.unlock`. It currently returns `UnavailableLocationRepository`. |
| `LiveLocationPublisher` with `publish(reading)` and `stopSharing()` | `data/location/LiveLocationPublisher.kt` | Calls the `updateLiveLocation` and `stopLiveLocation` callables (3.4). |
| `SosQueue.queue(clientAlertId, reading?)` | `data/location/LiveLocationPublisher.kt` | Saves the alert in the outbox (22.3). `CloudOutboxSender` then calls the `sendDistressAlert` callable once there is a connection, with the outbox client ID as `clientAlertId`. |
| `UserStatus` with `SAFE("safe")`, `IN_DANGER("in_danger")` and `UNKNOWN("unknown")` | `data/admin/AdminModels.kt` | `fromWire()` maps anything it doesn't recognise to `UNKNOWN`. |
| `UserStatusEntry`, `AlertEntry`, `StaffProfile`, `LiveLocationEntry` | `data/admin/AdminModels.kt` | |
| `AdminRepository` | `data/admin/AdminRepository.kt` | Provides `observeUserStatuses`, `observeActiveAlerts`, `observeLiveLocation(uid)`, `observeStaff`, `resolveAlert` and `assignStaff`. |
| `AdminModule.createRepository(clients)` and `createMfaRepository(clients)` | `data/admin/AdminModule.kt` | Both currently return the `Unavailable*` implementations. |
| `AdminMfaRepository` and `TotpEnrollment` | `data/auth/AdminMfaRepository.kt` | Provides `resolveSignIn(challenge, code)`, `hasSecondFactor`, `isSecondFactorRequired`, `startTotpEnrollment` and `finishTotpEnrollment`. |
| `CloudFunctions` (callable names) | `data/remote/CloudFunctions.kt` | Must match `functions/src/index.ts`. |
| `UserStatusDto`, `StaffProfileDto` | `data/remote/dto/UserStatusDto.kt` | `AlertDto` and `LiveLocationDto` already exist. |
| `FirestorePaths.USER_STATUS`, `STAFF_PROFILES`, `CONFIG`, `ADMIN_SECURITY_DOC` | `data/remote/FirestorePaths.kt` | |
| Admin custom claim | `role == "admin"` | The claim key is `FirebaseAuthRepository.ROLE_CLAIM` (`"role"`) and the value is `Role.ADMIN.claim`. |

### Navigation (lead-owned)
- **Survivor dashboard:** the `ShareLocation` destination renders `ShareLocationRoute(getLocationRepository, getLiveLocationPublisher, getSosQueue, modifier)` from `ui/location/ShareLocationRoute.kt`. It's passed in through the `shareLocationContent` slot of `DashboardScreen`.
- **Admin dashboard:** `Screen.Admin` in `MainActivity` renders `AdminRoute(authState, repository, mfa, onExit)` from `ui/admin/AdminRoute.kt`.
  - **Entry:** cover → Settings → Log in → a successful sign-in with `Role.ADMIN` (`AuthCompletion.SignedIn(ADMIN)`).
  - **Exit:** `onExit` signs the admin out and returns to the cover.
  - **Privacy:** FLAG_SECURE is on (every screen except the cover), and backgrounding exits to the cover.
- `AuthViewModel(manager, mfa)` takes the `AdminMfaRepository` and exposes `authState`.

## Firestore schema (all server-written through Cloud Functions; clients only read)

| Path | Fields | Read allowed for |
|---|---|---|
| `liveLocations/{survivorUid}` | `latitude: number` (−90..90), `longitude: number` (−180..180), `accuracyMeters: number` (≥0), `viewers: string[]` (set by the server from accepted pairings), `updatedAt: timestamp` | The owner, a uid in `viewers`, or an admin |
| `userStatus/{survivorUid}` | `status: "safe" \| "in_danger"`, `lastSeenAt: timestamp?`, `activeAlertId: string?`, `assignedStaffUid: string?`, `updatedAt: timestamp` | The owner or an admin |
| `alerts/{alertId}` | As `AlertDto`: `survivorUid`, `latitude`, `longitude`, `accuracyMeters`, `status` (`active` \| `acknowledged` \| `cancelled` \| `resolved`), `recipientUids`, `acknowledgements`, `mapLinkToken`, `mapLinkExpiresAt`, `createdAt`. `alertId` is the SHA-256 hex of `alert:{uid}:{clientAlertId}`. | The survivor, the recipients, or an admin |
| `staffProfiles/{adminUid}` | `displayName`, `title`, `phone`, `email`, `updatedAt` | An admin |
| `config/adminSecurity` | `mfaRequired: bool` | Any signed-in user |

- **`config/adminSecurity` behaviour:** a missing doc or a missing field means `true`. Only the emulator demo seed sets it to `false`.
- **Admin access:** `isAdmin()` in the rules, and `requireAdmin()` in the functions, mean `role == "admin"` AND (the token has `firebase.sign_in_second_factor` OR `config/adminSecurity.mfaRequired == false`).
- **Who counts as a survivor:** the admin user list comes from `users` where `role == "survivor"` (admins can already read `users`), joined with `userStatus` (missing status is shown as `UNKNOWN`).

## Cloud Functions (`functions/src`, region `northamerica-northeast1`)

| Callable | Caller | Effect |
|---|---|---|
| `updateLiveLocation({latitude, longitude, accuracyMeters})` | survivor | Validates the ranges and sets `viewers` to the trusted uids of the caller's accepted pairings. Writes `liveLocations/{uid}` with a server `updatedAt`, then upserts `userStatus/{uid}.lastSeenAt`. |
| `stopLiveLocation()` | survivor | Deletes `liveLocations/{uid}`. |
| `sendDistressAlert({clientAlertId, latitude?, longitude?, accuracyMeters?})` | survivor | Idempotent per `clientAlertId`. Creates `alerts/{id}` with status `active`, with the recipients taken from pairings. Sets `userStatus` to `in_danger` and `activeAlertId`. |
| `resolveAlert({alertId})` | admin | Sets the alert's status to `resolved`. Sets `userStatus` to `safe` if it was the active alert. Writes the audit log. |
| `setRole({uid, role})` | admin | `role` is `survivor`, `trusted` or `admin`. Admins can't change their own role. Sets the custom claim, mirrors it to `users/{uid}.role` and writes the audit log. `setAdminRole` stays as a wrapper. |
| `assignSupportStaff({survivorUid, staffUid})` | admin | `staffUid` must be an admin with a staff profile. Writes `userStatus.assignedStaffUid` and the audit log. |
| `upsertStaffProfile({displayName, title, phone, email})` | admin | Writes `staffProfiles/{callerUid}`. |
| `eraseMyCloudData({deleteAccount?})` | survivor | Deletes the caller's cloud data (13.3) and keeps alerts, the audit log and support-case records as evidence (needs team agreement). Writes the audit log. See `functions/README.md`. |

### Return values and errors (as built)
- **`updateLiveLocation`:** returns `{viewerCount}`.
- **`stopLiveLocation`:** returns `{stopped: true}`.
- **`sendDistressAlert`:** returns `{alertId}`. If it's called without a location, the alert has no `latitude`/`longitude`, so `AlertDto` reads `0.0`. The admin UI treats lat = lng = 0 as "no fix" and falls back to `liveLocations/{uid}`.
- **`resolveAlert`:** returns `{alertId, status: "resolved"}` and also writes `resolvedAt` and `resolvedBy`.
- **Admin without a second factor (when it's required):** `permission-denied` with details `{reason: "mfa-required"}`.
- **`setRole` on yourself:** `failed-precondition`.

## File ownership map

| Owner | Files and packages |
|---|---|
| **Lead (only)** | `app/build.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `app/src/main/AndroidManifest.xml`, `MainActivity.kt`, `ui/dashboard/DashboardScreen.kt` (the navigation), `core/AppContainer.kt`, `firebase/firestore.rules`, `firebase/storage.rules`, `firebase.json`, `firebase.test.json`, `docs/saad/contracts.md`, the contract files listed above (only additive changes, through the lead) |
| **A: location client** | `data/location/*` (except `LocationReading.kt`, the `LocationRepository.kt` interface and `LiveLocationPublisher.kt`, which are contracts), `data/local/entity/LastLocationEntity.kt`, `data/local/dao/LastLocationDao.kt`, `data/local/DealsDatabase.kt` (adding the entity, plus version 2 and its migration), `app/schemas/**`, `ui/location/*`, the matching tests under `app/src/test/.../location/`, `app/src/androidTest/.../location/` and `app/src/test/.../data/local/` |
| **B: backend and rules** | `functions/src/*` (new modules plus `index.ts` exports), `functions/test/**`, `functions/scripts/*` (including the demo seed), `functions/README.md`, `firebase/firestore.rules.proposed` (a proposal the lead merges) |
| **C: admin UI** | `ui/admin/*`, `data/admin/*` (implementations), `data/auth/FirebaseAdminMfaRepository.kt`, `ui/auth/*` (MFA challenge step only), `data/auth/AuthErrorMapper.kt` (MFA mapping only), the matching tests under `app/src/test/.../admin/`, `app/src/test/.../ui/auth/` and `app/src/androidTest/.../admin/` |
| **D: contacts fix** | `data/repository/ContactRepository.kt`, a new `ui/dashboard/TrustedContactSaver.kt` (or similar helper), `app/src/test/.../data/repository/ContactRepositoryTest.kt` |

**Rule:** if you need a change in a file you don't own, describe the exact edit in your final report and the lead applies it.

## Conventions
- **Manual DI:** everything goes through `AppContainer` and the `*Module` factories, with no Hilt.
- **State:** ViewModels expose `StateFlow`. Screens are stateless composables with `Route` wrappers.
- **Tests:** JVM tests use Robolectric `@Config(sdk = [36])` with in-memory Room, following `NoteRepositoryTest`.
- **No logging** of coordinates, codes, emails or message content. Use `BuildConfig.DEBUG`-gated `Log.w` with operation names only.
- **Cover wording:** any string visible outside the hidden app, including the system permission rationale, must read like a deals app.
- **Build environment:** set `JAVA_HOME="D:/Program Files/Android Studio/jbr"` and `ANDROID_HOME="D:/Android/SDK"`. For functions tests, run `cd functions && npm test`, with the Java bin from that JDK on `PATH`.
