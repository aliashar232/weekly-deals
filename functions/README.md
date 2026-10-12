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

## Account roles (design doc 3.2.4)

Each account has exactly one role, kept in the custom claim `role` and mirrored in `users/{uid}` as `{ role, createdAt }`. No email or other personal data is stored there. Clients can't write `users/{uid}`; only these functions can. Functions run in `northamerica-northeast1`, so the app must call them in that region.

| Callable | Who may call | Errors |
| --- | --- | --- |
| `completeSignUp({ role, inviteCode?, publicKey? })` | Any signed-in account without a role. `role` is `"survivor"` or `"trusted"`. A trusted sign-up must send the survivor's `inviteCode` and the device's message `publicKey`: the invite is redeemed and the pairing created in the same transaction, and on any failure no role, `users` doc or pairing is left behind. A survivor request must not send `inviteCode`. | `unauthenticated`, `invalid-argument` (any other role, including `"admin"`, or a missing/extra invite field), `already-exists`, plus the invite errors of `acceptTrustedContactInvite` |
| `setAdminRole({ uid })` | Admins only (`token.role == "admin"`). Writes an `auditLog` entry. | `unauthenticated`, `permission-denied`, `invalid-argument`, `not-found` |

After `completeSignUp` succeeds, the app must refresh the ID token (`getIdToken(true)`) to pick up the new claim.

## Trusted contacts and encrypted messages

The invite and pairing callables use the account role from the verified Auth token. Contact names, phone numbers, email addresses, and private notes stay in the phone's SQLCipher database. The backend stores the opaque local contact id, Firebase UIDs, and public message keys only.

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

Firebase Auth is the account store. `users/{uid}` is only the server-written role mirror; adding more Firestore user fields does not make an Auth account available in another Firebase project. The manual emulator command now imports/exports local test accounts so they survive normal emulator restarts. Accounts created in the Auth emulator are separate from production accounts.

## Creating the first admin

Admin accounts are created only by the support organization. The first one is made with `scripts/bootstrapAdmin.ts`, and every later admin is granted by an existing admin through `setAdminRole`.

1. In the Firebase console, go to Project settings > Service accounts and generate a private key. Store it outside the repository and never commit it.
2. Run:

   ```sh
   export GOOGLE_APPLICATION_CREDENTIALS=/secure/path/service-account.json
   npm run bootstrap-admin -- --project <firebase-project-id>
   ```

3. Type the admin's email and a password of at least 12 characters at the prompts. The password isn't echoed, and neither value goes into shell history. The script prints only the new account's uid.
4. Sign in as the new admin and enroll an authenticator app (TOTP).

Safety checks:
- The script refuses to run if an admin already exists. Pass `--allow-additional` only for a deliberate recovery.
- It always creates a new account and never promotes an existing one.
- It writes a `bootstrapAdmin` entry to the audit log.

To try the script locally, start the emulators with `npx firebase emulators:start --only auth,firestore --project demo-deals`. Then, in a second terminal, set `FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099` and `FIRESTORE_EMULATOR_HOST=127.0.0.1:8080` instead of `GOOGLE_APPLICATION_CREDENTIALS` and run it with `--project demo-deals`.
