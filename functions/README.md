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
| `npm test` | Builds, starts the Auth, Firestore and Functions emulators, and runs every Jest test (callables and rules). CI runs this. |
| `npm run test:rules` | Security Rules tests only (Firestore emulator only). |
| `npm run typecheck` | Type-checks source, tests and scripts. |
| `npm run serve` | Starts the emulators for manual testing, and forwards their ports to a running Android emulator or device. |
| `npm run android` | Forwards the ports again, after the Android emulator or adb restarts. |

## Account roles (design doc 3.2.4)

Each account has exactly one role, kept in the custom claim `role` and mirrored in `users/{uid}` as `{ role, createdAt }`. No email or other personal data is stored there. Clients can't write `users/{uid}`; only these functions can. Functions run in `northamerica-northeast1`, so the app must call them in that region.

| Callable | Who may call | Errors |
| --- | --- | --- |
| `completeSignUp({ role })` | Any signed-in account without a role. `role` is `"survivor"` or `"trusted"`. | `unauthenticated`, `invalid-argument` (any other role, including `"admin"`), `already-exists` |
| `setAdminRole({ uid })` | Admins only (`token.role == "admin"`). Writes an `auditLog` entry. | `unauthenticated`, `permission-denied`, `invalid-argument`, `not-found` |

After `completeSignUp` succeeds, the app must refresh the ID token (`getIdToken(true)`) to pick up the new claim.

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
