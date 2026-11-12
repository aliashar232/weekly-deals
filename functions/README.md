# Backend: Cloud Functions and Security Rules

This folder contains the Cloud Functions (TypeScript, Node 22, region `northamerica-northeast1`) and their tests. Security Rules live in `../firebase/`, and the emulator config is in `../firebase.json`. The tests run locally against the Firebase Local Emulator Suite using the `demo-deals` project, which can never touch a real Firebase project.

The team project is on the Blaze plan, and these functions are deployed there with the Firestore rules and indexes (`firebase deploy --only functions,firestore:rules,firestore:indexes,storage --project <project-id>` from the repository root). Deploying Functions needs Blaze; a project on the free Spark plan can still take the rules and indexes.

The Android app uses Firebase Authentication and Firestore directly for account roles, trusted-contact invites, pairings, encrypted messages, and selected profile sharing. Those flows need no Cloud Functions and do not call the legacy role/pairing/profile functions. SOS alerts, live location, support cases, admin operations, last-seen and data erasure call the deployed callables. Story 20's optional encrypted remote document sharing uses only its document callables and Storage; local private imports/previews do not need that service. Notifications retain their existing message trigger. The team project's Storage bucket is `com-example-myfirstapp-fb6da.firebasestorage.app` in `northamerica-northeast1`; deploy its rules with `firebase deploy --only storage`. Without a configured document bucket, authentication/pairing remain available and the document UI reports remote sharing as unavailable.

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
| `npm test` | Builds, starts Auth, Firestore, Functions and Storage on isolated test ports, and runs every Jest test (callables and rules) without touching the manual emulator session. CI runs this. |
| `npm run test:rules` | Security Rules tests only on the isolated Firestore emulator. |
| `npm run typecheck` | Type-checks source, tests and scripts. |
| `npm run serve` | Starts the emulators for manual testing, saves Auth/Firestore data in the ignored `.emulator-data` folder, and forwards their ports to a running Android emulator or device. |
| `npm run android` | Forwards the ports again, after the Android emulator or adb restarts. |
| `npm run seed-demo` | Seeds the local emulators with demo accounts for the admin dashboard demo. See [Demo seed](#demo-seed-emulators-only). |

## Legacy callable account roles (design doc 3.2.4)

These callable functions are deployed and covered by emulator tests. Admins call `setRole` from the app, but sign-up does not call `completeSignUp` yet; it instead stores a self-selected `survivor` or `trusted` role in `users/{uid}`; Firestore rules prohibit clients from creating an `admin` role or changing a role later. No email or other personal data is stored in that document.

| Callable | Who may call | Errors |
| --- | --- | --- |
| `completeSignUp({ role, inviteCode?, publicKey? })` | Any signed-in account without a role. `role` is `"survivor"` or `"trusted"`. A trusted sign-up must send the survivor's `inviteCode` and the device's message `publicKey`: the invite is redeemed and the pairing created in the same transaction, and on any failure no role, `users` doc or pairing is left behind. A survivor request must not send `inviteCode`. | `unauthenticated`, `invalid-argument` (any other role, including `"admin"`, or a missing/extra invite field), `already-exists`, plus the invite errors of `acceptTrustedContactInvite` |
| `setRole({ uid, role })` | Admins only (see [Admin access](#admin-access-and-mfa)). `role` is `"survivor"`, `"trusted"` or `"admin"`. An admin can't change their own role. Keeps the account's other claims, mirrors `users/{uid}.role` and writes an `auditLog` entry. | `unauthenticated`, `permission-denied`, `invalid-argument`, `failed-precondition` (own role), `not-found` |
| `setAdminRole({ uid })` | Admins only. Same as `setRole` with `role: "admin"`, kept for existing callers. Writes an `auditLog` entry. | `unauthenticated`, `permission-denied`, `invalid-argument`, `not-found` |

Because sign-up skips `completeSignUp`, survivor and trusted roles are not custom claims as design doc 3.2.4 describes; moving sign-up onto it is a separate story.

## Legacy callable trusted-contact flow and encrypted messages

The callable flow below is deployed and covered by emulator tests, but the app does not use it; only `listTrustedContactPairings` is called, for last-seen. The app creates direct Firestore invites using a 20-character random code, stores only its SHA-256 hash, and uses Firestore rules to restrict redemption and pairing. Contact names, phone numbers, email addresses, and private notes stay in the phone's SQLCipher database. Firestore stores the opaque local contact id, Firebase UIDs, and public message keys only.

| Callable | Who may call | Result |
| --- | --- | --- |
| `createTrustedContactInvite({ contactId, publicKey })` | Signed-in survivors | Returns an 8-character, one-use code that expires in 24 hours. The server stores only the SHA-256 hash of the code. |
| `acceptTrustedContactInvite({ code, publicKey })` | Signed-in trusted accounts | Atomically consumes the code and creates a pairing plus a server-owned conversation with both members. |
| `listTrustedContactPairings()` | Signed-in survivors and trusted accounts | Returns only the caller's accepted pairings, peer UID, conversation ID, and public keys. |

Invite redemption is limited to 10 attempts per account per 15-minute window. Message documents are append-only ciphertext under `conversations/{conversationId}/messages/{messageId}`; Firestore rules check membership, sender identity, payload shape, size, and server timestamp. Pairing uses P-256 ECDH and AES-256-GCM on the devices. The private key is wrapped by Android Keystore and is never sent to Firebase; only public keys are stored in Firestore. Losing the app's device-bound key prevents that device from decrypting the old conversation history.

`listTrustedContactPairings` also returns `partnerLastSeenAt` (epoch ms or `null`). It is set only for a trusted caller, and only while the survivor has last-seen sharing on.

## Last-seen sharing (#10)

Off by default. While it is off the server stores no last-seen time at all; `presence/{uid}` is readable by no client.

| Callable | Who may call | Result |
| --- | --- | --- |
| `lastSeenSharing({ enabled? })` | Signed-in survivors | Reads the setting, or sets it when `enabled` is given. Turning it off deletes the stored time. Returns `{ enabled }`. |
| `recordLastSeen()` | Signed-in survivors | Stores the current server time only while sharing is on. Returns `{ recorded }`. The app calls it after each unlock. |

## Anonymous support (#34)

A case is `supportCases/{caseId}` `{ caseNumber, status, displayName, createdAt, lastMessageAt }` with its messages in `supportCases/{caseId}/messages/{clientMessageId}` `{ body, fromStaff, sentAt }`. The link from case to survivor is `caseLinks/{caseId}`, which no client can read; rules use it so only the case's survivor and admins can read a case. Message text is plain text in Firestore (it is encrypted in the survivor's local SQLCipher database), so read access is limited by those rules.

| Callable | Who may call | Result |
| --- | --- | --- |
| `sendSupportMessage({ caseId, clientMessageId, text, anonymous, displayName? })` | Signed-in survivors | With `caseId: null`, opens a case with a random `CASE-XXXXXX` number. `displayName` is required when `anonymous` is false and is cleared by an anonymous send. Retrying the same `clientMessageId` never duplicates. Someone else's `caseId` gives `not-found`. Returns `{ caseId, caseNumber }`. |
| `replySupportMessage({ caseId, clientMessageId, text })` | Admins only | Adds a staff message, writes an `auditLog` entry (no text) and notifies the survivor like a chat message ("New deal found!"). |

## Sandbox wallet (46.2)

Test funds only: no card, bank or payment provider is involved and nothing sends a notification or receipt. `wallets/{uid}` `{ balanceCents, currency, updatedAt }` and `wallets/{uid}/transactions/{txId}` `{ amountCents, type: "sandbox_topup", createdAt, clientTxId }` are readable only by the owning survivor (not admins), and no client can write them. The app reads them directly, so there is no `getWallet` callable.

| Callable | Who may call | Result |
| --- | --- | --- |
| `addSandboxFunds({ amountCents, clientTxId })` | Signed-in survivors (role from `users/{uid}`, claim as fallback) | Adds 1 to 50,000 cents ($500) while the balance stays at most 1,000,000 cents ($10,000), updating the balance and adding a transaction in one transaction. Retrying the same `clientTxId` credits nothing more; reusing it for another amount gives `already-exists`. Returns `{ txId, balanceCents, credited }`. |

Firebase Auth is the account store. `users/{uid}` is only the server-written role mirror; adding more Firestore user fields does not make an Auth account available in another Firebase project. The manual emulator command now imports/exports local test accounts so they survive normal emulator restarts. Accounts created in the Auth emulator are separate from production accounts.

## Encrypted documents and support-case pairing (Story 20)

The survivor creates a one-use, 24-hour document support-case invite. An authenticated admin
accepts it with their device's P-256 public key. Only the owner can publish a document to that
accepted case. Pairing grants no access to private documents or notes. The client generates a
separate AES-256-GCM file key and wraps it using the case's device-to-device ECDH key; the vault
keyset is never uploaded. Storage receives ciphertext only. `sharedDocs` authorization and
wrapped keys are written by callables, not directly by clients. Revocation deletes authorization
before ciphertext cleanup. Already downloaded copies cannot be recalled.

Callables: `createDocumentCaseInvite`, `acceptDocumentCaseInvite`, `listDocumentCases`,
`publishSharedDocument`, and `revokeSharedDocument`. The existing `supportCases` status and
server-only `caseLinks` join hold the pairing, without private note/document content.

Debug Storage uses `demo-deals.appspot.com` on the Storage emulator (manual port 9199, test
port 19199). `npm run serve` now starts Storage as well. Live projects must provision a Storage
bucket, set `firebase.storageBucket` in ignored `local.properties` (or `FIREBASE_STORAGE_BUCKET`),
and deploy the document callables plus Firestore/Storage rules through the team's approved
deployment process. The client bucket must match the backend's configured default bucket.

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

## Erase my cloud data (backlog 13.3)

Settings → Erase my data calls this before the phone wipe (13.2), while the survivor is still signed in. Code and the authoritative list: `src/erase.ts`.

| Callable | Who may call | Effect | Errors |
| --- | --- | --- | --- |
| `eraseMyCloudData({ deleteAccount? })` | Survivors (role from `users/{uid}`, else the legacy claim). An account with neither, i.e. a retry after `users/{uid}` was already erased, is also accepted and can only erase what is keyed to its own uid. | Deletes the caller's data listed below with the Admin SDK and writes an `auditLog` entry `{ action: "eraseCloudData", actorUid, at }` (no other data). `deleteAccount` (default `false`) also deletes the Firebase Auth account, which signs it out everywhere and can never be undone; the app sends `false`, so a survivor whose erase failed offline can sign in and repeat it. Idempotent: a retry deletes whatever is left. Returns `{ erased: true, accountDeleted }`. | `unauthenticated`, `permission-denied`, `invalid-argument` (non-boolean `deleteAccount`) |

**Deleted:** `users/{uid}` with `devices` and `inbox`; `liveLocations/{uid}`, `userStatus/{uid}`, `presence/{uid}`, `sharedProfiles/{uid}`, `pairingRateLimits/{uid}`; `wallets/{uid}` with its `transactions` (sandbox test money, 46.2); `sharedDocs` where `ownerUid == uid` and every Storage object under `shared/{uid}/`; `conversations` the caller is a member of, with their `messages`; `pairings` and `invites` where `survivorUid == uid`.

**Kept: needs team agreement (conflict 7).** Nothing in these is stripped or anonymised yet.

| Kept | Why |
| --- | --- |
| `alerts/{id}`, and an active alert's `medical/info` until `resolveAlert` deletes it | Evidence that an alert was raised, when and to whom. |
| `auditLog` | Staff accountability; entries hold uids and actions, never message text or coordinates. |
| `supportCases/{id}` with `messages`, `caseLinks/{id}`, `supportCaseNumbers`, `documentCaseInvites` | Support-staff case records. `caseLinks` still joins a case to the uid, and a case can hold a `displayName`. |

Open points for the team: the rules call an archived chat evidence, but the trusted-contact chats are deleted here as the backlog item asks; documents shared with a support case are deleted too, so staff lose access to them; a trusted contact's own `inbox` entries for a deleted chat are their data and are left alone.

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
