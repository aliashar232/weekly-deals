# Backend: Cloud Functions and Security Rules

Cloud Functions (TypeScript, Node 22) and their tests. Security Rules live in `../firebase/`, and the emulator config is in `../firebase.json`. Everything runs locally against the Firebase Local Emulator Suite using the `demo-deals` project, which can never touch a real Firebase project.

## Setup

1. Node 22 and Java 21 or newer (the Firestore emulator needs Java). If `java -version` shows an older Java, use Android Studio's bundled JDK. In Git Bash:

   ```sh
   export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
   export PATH="$JAVA_HOME/bin:$PATH"
   ```

2. `npm install` in this folder. The Firebase CLI is a dev dependency, so no global install is needed.

## Commands

| Command | What it does |
| --- | --- |
| `npm test` | Builds, starts Auth, Firestore and Functions on isolated test ports, and runs every Jest test (callables and rules) without touching the manual emulator session. CI runs this. |
| `npm run test:rules` | Security Rules tests only on the isolated Firestore emulator. |
| `npm run typecheck` | Type-checks source, tests and scripts. |
| `npm run serve` | Starts the emulators for manual testing, saves Auth/Firestore data in the ignored `.emulator-data` folder, and forwards their ports to a running Android emulator or device. |
| `npm run android` | Forwards the ports again, after the Android emulator or adb restarts. |
| `npm run seed-demo` | Seeds the local emulators with demo accounts for the admin dashboard demo. See [Demo seed](#demo-seed-emulators-only). |

## Account roles (design doc 3.2.4)

Each account has exactly one role, kept in the custom claim `role` and mirrored in `users/{uid}` as `{ role, createdAt }`. No email or other personal data is stored there. Clients can't write `users/{uid}`; only these functions can. Functions run in `northamerica-northeast1`, so the app must call them in that region.

| Callable | Who may call | Errors |
| --- | --- | --- |
| `completeSignUp({ role })` | Any signed-in account without a role. `role` is `"survivor"` or `"trusted"`. | `unauthenticated`, `invalid-argument` (any other role, including `"admin"`), `already-exists` |
| `setRole({ uid, role })` | Admins only (see [Admin access](#admin-access-and-mfa)). `role` is `"survivor"`, `"trusted"` or `"admin"`. An admin can't change their own role. Keeps the account's other claims, mirrors `users/{uid}.role` and writes an `auditLog` entry. | `unauthenticated`, `permission-denied`, `invalid-argument`, `failed-precondition` (own role), `not-found` |
| `setAdminRole({ uid })` | Admins only. Same as `setRole` with `role: "admin"`, kept for existing callers. Writes an `auditLog` entry. | `unauthenticated`, `permission-denied`, `invalid-argument`, `not-found` |

After `completeSignUp` succeeds, the app must refresh the ID token (`getIdToken(true)`) to pick up the new claim.

## Trusted contacts and encrypted messages

The invite and pairing callables use the account role from the verified Auth token. Contact names, phone numbers, email addresses, and private notes stay in the phone's SQLCipher database. The backend stores the opaque local contact id, Firebase UIDs, and public message keys only.

| Callable | Who may call | Result |
| --- | --- | --- |
| `createTrustedContactInvite({ contactId, publicKey })` | Signed-in survivors | Returns an 8-character, one-use code that expires in 24 hours. The server stores only the SHA-256 hash of the code. |
| `acceptTrustedContactInvite({ code, publicKey })` | Signed-in trusted accounts | Atomically consumes the code and creates a pairing plus a server-owned conversation with both members. |
| `listTrustedContactPairings()` | Signed-in survivors and trusted accounts | Returns only the caller's accepted pairings, peer UID, conversation ID, and public keys. |

Invite redemption is limited to 10 attempts per account per 15-minute window. Message documents are append-only ciphertext under `conversations/{conversationId}/messages/{messageId}`; Firestore rules check membership, sender identity, payload shape, size, and server timestamp. Pairing uses P-256 ECDH and AES-256-GCM on the devices. The private key is wrapped by Android Keystore and is never sent to Firebase; only public keys are stored in Firestore. Losing the app's device-bound key prevents that device from decrypting the old conversation history.

Firebase Auth is the account store. `users/{uid}` is only the server-written role mirror; adding more Firestore user fields does not make an Auth account available in another Firebase project. The manual emulator command now imports/exports local test accounts so they survive normal emulator restarts. Accounts created in the Auth emulator are separate from production accounts.

## Admin access and MFA

An admin is an account with `role == "admin"` **and** a second factor on the current sign-in: Identity Platform puts `firebase.sign_in_second_factor` (for example `"totp"`) in the ID token. Every admin-only callable checks this through `requireAdmin()` in `src/auth.ts`, and the Firestore rules apply the same check in `isAdmin()`. The decision itself is in `src/adminGate.ts`.

`config/adminSecurity` holds `{ mfaRequired: boolean }`. A missing document or field means MFA is required. Only `false` switches the check off, and only the emulator demo seed sets it. Clients can read `config` but no client can write it.

## Location, alerts and the admin dashboard (backlog 3.4, 35)

All of these documents are written only by these callables; the rules deny every client write. Coordinates are never logged.

| Callable | Who may call | Effect | Errors |
| --- | --- | --- | --- |
| `updateLiveLocation({ latitude, longitude, accuracyMeters })` | Survivors | Writes `liveLocations/{uid}` with exactly `latitude`, `longitude`, `accuracyMeters`, `viewers` and a server `updatedAt`. `viewers` is recomputed on every call from the caller's accepted pairings. Upserts `userStatus/{uid}.lastSeenAt` (created as `safe`; an existing status is never changed). Returns `{ viewerCount }`. | `unauthenticated`, `permission-denied`, `invalid-argument` (latitude -90..90, longitude -180..180, accuracy 0..100000 m, finite numbers) |
| `stopLiveLocation()` | Survivors | Deletes `liveLocations/{uid}`. | `unauthenticated`, `permission-denied` |
| `sendDistressAlert({ clientAlertId, latitude?, longitude?, accuracyMeters? })` | Survivors | Minimal piece for the 35.6 demo; the full SOS flow is another story. Creates `alerts/{sha256("alert:" + uid + ":" + clientAlertId)}` with status `active`, the accepted pairings' trusted uids as `recipientUids`, and a 24-hour `mapLinkExpiresAt`. Without a location, `latitude`/`longitude` are left out and `accuracyMeters` is 0. Sets `userStatus` to `in_danger` with `activeAlertId`, and updates `liveLocations` if a location was given. Idempotent per `clientAlertId`. Returns `{ alertId }`. | `unauthenticated`, `permission-denied`, `invalid-argument` (`clientAlertId` must match `^[A-Za-z0-9_-]{8,64}$`) |
| `resolveAlert({ alertId })` | Admins | Sets the alert's status to `resolved` with `resolvedAt` and `resolvedBy`. If it was the survivor's active alert, sets `userStatus` back to `safe` with `activeAlertId: null`. Writes an `auditLog` entry. Resolving a resolved alert does nothing. | `unauthenticated`, `permission-denied`, `invalid-argument`, `not-found` |
| `upsertStaffProfile({ displayName, title, phone, email })` | Admins | Replaces `staffProfiles/{callerUid}`. `displayName` is required (1-100 characters); `title` up to 100, `phone` up to 32, `email` up to 254 and must look like an email. | `unauthenticated`, `permission-denied`, `invalid-argument` |
| `assignSupportStaff({ survivorUid, staffUid })` | Admins | The survivor's `users` doc must have role `survivor`; the staff member's must have role `admin` and a `staffProfiles` doc. Sets `userStatus/{survivorUid}.assignedStaffUid` and writes an `auditLog` entry. | `unauthenticated`, `permission-denied`, `invalid-argument`, `not-found`, `failed-precondition` |

## Demo seed (emulators only)

`scripts/seedDemo.ts` prepares the local emulators for the admin dashboard demo. It refuses to run unless `FIREBASE_AUTH_EMULATOR_HOST` and `FIRESTORE_EMULATOR_HOST` point at localhost, the project id starts with `demo-`, and `GOOGLE_APPLICATION_CREDENTIALS` is unset.

```sh
# with `npm run serve` running in another terminal
FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099 FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 npm run seed-demo
```

It sets `config/adminSecurity.mfaRequired` to `false`, then creates or resets three accounts that share the printed demo password: `demo-admin@example.test` (admin, with a staff profile), `demo-survivor@example.test` and `demo-trusted@example.test`. It assigns the admin as the survivor's support staff. It's safe to run again.

It does not pair the survivor and trusted accounts. The app checks that a pairing's public keys match the keys in each phone's Android Keystore, so a seeded pairing would break messaging. Pair them in the app with an invite code, which also makes the trusted account a viewer of the survivor's live location and a recipient of alerts.

## Creating the first admin

Admin accounts are created only by the support organization. The first one is made with `scripts/bootstrapAdmin.ts`, and every later admin is granted by an existing admin through `setAdminRole`.

1. In the Firebase console, go to Project settings > Service accounts and generate a private key. Store it outside the repository and never commit it.
2. Run:

   ```sh
   export GOOGLE_APPLICATION_CREDENTIALS=/secure/path/service-account.json
   npm run bootstrap-admin -- --project <firebase-project-id>
   ```

3. Type the admin's email and a password of at least 12 characters at the prompts. The password isn't echoed, and neither value goes into shell history. The script prints only the new account's uid.
4. Sign in as the new admin and enroll an authenticator app (TOTP). Until then the account is not treated as an admin, because admin access needs a second factor.

Safety checks:
- The script refuses to run if an admin already exists. Pass `--allow-additional` only for a deliberate recovery.
- It always creates a new account and never promotes an existing one.
- It writes a `bootstrapAdmin` entry to the audit log.

To try the script locally, start the emulators with `npx firebase emulators:start --only auth,firestore --project demo-deals`. Then, in a second terminal, set `FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099` and `FIRESTORE_EMULATOR_HOST=127.0.0.1:8080` instead of `GOOGLE_APPLICATION_CREDENTIALS` and run it with `--project demo-deals`.
