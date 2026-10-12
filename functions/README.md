# Optional backend: Cloud Functions and Security Rules

This folder contains optional Cloud Functions (TypeScript, Node 22) and their tests. Security Rules live in `../firebase/`, and the emulator config is in `../firebase.json`. Everything runs locally against the Firebase Local Emulator Suite using the `demo-deals` project, which can never touch a real Firebase project.

The Android app uses Firebase Authentication and Firestore directly for account roles, trusted-contact invites, pairings, encrypted messages, and selected profile sharing. Those flows remain Spark-compatible and do not call the legacy role/pairing/profile functions. Story 20's optional encrypted remote document sharing uses only its document callables and Storage; local private imports/previews do not need that service. Notifications retain their existing message trigger. A live deployment of these optional services requires the team's approved billing-enabled backend and Storage setup; this integration does not deploy services or change live configuration. Without a configured document bucket, authentication/pairing remain available and the document UI reports remote sharing as unavailable.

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

## Legacy callable account roles (design doc 3.2.4)

These callable functions are retained for local emulator tests and a future billing-enabled deployment. The Spark app instead stores a self-selected `survivor` or `trusted` role in `users/{uid}`; Firestore rules prohibit clients from creating an `admin` role or changing a role later. No email or other personal data is stored in that document.

| Callable | Who may call | Errors |
| --- | --- | --- |
| `completeSignUp({ role })` | Any signed-in account without a role. `role` is `"survivor"` or `"trusted"`. | `unauthenticated`, `invalid-argument` (any other role, including `"admin"`), `already-exists` |
| `setAdminRole({ uid })` | Admins only (`token.role == "admin"`). Writes an `auditLog` entry. | `unauthenticated`, `permission-denied`, `invalid-argument`, `not-found` |

The callable flow above is not used by the Spark app.

## Legacy callable trusted-contact flow and encrypted messages

The callable flow below remains for local emulator tests and is not used by the Spark app. The app creates direct Firestore invites using a 20-character random code, stores only its SHA-256 hash, and uses Firestore rules to restrict redemption and pairing. Contact names, phone numbers, email addresses, and private notes stay in the phone's SQLCipher database. Firestore stores the opaque local contact id, Firebase UIDs, and public message keys only.

| Callable | Who may call | Result |
| --- | --- | --- |
| `createTrustedContactInvite({ contactId, publicKey })` | Signed-in survivors | Returns an 8-character, one-use code that expires in 24 hours. The server stores only the SHA-256 hash of the code. |
| `acceptTrustedContactInvite({ code, publicKey })` | Signed-in trusted accounts | Atomically consumes the code and creates a pairing plus a server-owned conversation with both members. |
| `listTrustedContactPairings()` | Signed-in survivors and trusted accounts | Returns only the caller's accepted pairings, peer UID, conversation ID, and public keys. |

Invite redemption is limited to 10 attempts per account per 15-minute window. Message documents are append-only ciphertext under `conversations/{conversationId}/messages/{messageId}`; Firestore rules check membership, sender identity, payload shape, size, and server timestamp. Pairing uses P-256 ECDH and AES-256-GCM on the devices. The private key is wrapped by Android Keystore and is never sent to Firebase; only public keys are stored in Firestore. Losing the app's device-bound key prevents that device from decrypting the old conversation history.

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
