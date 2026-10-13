/**
 * Seeds the LOCAL EMULATORS for the admin-dashboard demo (backlog 35.6). It refuses to
 * run against anything but the Auth and Firestore emulators and a `demo-` project id.
 *
 * Creates (or resets) three demo accounts with fake example.test emails and one shared,
 * printed demo password: an admin with a staff profile, a survivor and a trusted contact.
 * Turns the admin second factor off (config/adminSecurity.mfaRequired = false) so the demo
 * admin can sign in without TOTP; never do that in a real project.
 *
 * It does NOT create the survivor <-> trusted pairing: the app checks that a pairing's
 * public keys match the keys held in each phone's Android Keystore, so a seeded pairing
 * would break messaging. Pair the two demo accounts in the app with an invite code.
 *
 * Usage (with `npm run serve` running in another terminal):
 *   FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099 FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 npm run seed-demo
 */
import { initializeApp } from "firebase-admin/app";
import { getAuth, UserRecord } from "firebase-admin/auth";
import { FieldValue, getFirestore } from "firebase-admin/firestore";

const DEMO_PASSWORD = "demo-password-123";
const LOCAL_HOSTS = new Set(["127.0.0.1", "localhost", "[::1]", "::1"]);

const ACCOUNTS = {
  admin: { email: "demo-admin@example.test", role: "admin" },
  survivor: { email: "demo-survivor@example.test", role: "survivor" },
  trusted: { email: "demo-trusted@example.test", role: "trusted" },
} as const;

function parseProject(argv: string[]): string {
  let projectId = "demo-deals";
  for (let i = 0; i < argv.length; i++) {
    if (argv[i] === "--project") projectId = argv[++i] ?? "";
    else throw new Error(`Unknown argument: ${argv[i]}`);
  }
  return projectId;
}

function isLocalHost(hostAndPort: string | undefined): boolean {
  if (!hostAndPort) return false;
  const host = hostAndPort.startsWith("[") ? hostAndPort.slice(0, hostAndPort.indexOf("]") + 1) : hostAndPort.split(":")[0];
  return LOCAL_HOSTS.has(host);
}

/** Every check must pass, or nothing is written. */
function requireLocalEmulators(projectId: string): void {
  if (!isLocalHost(process.env.FIREBASE_AUTH_EMULATOR_HOST) || !isLocalHost(process.env.FIRESTORE_EMULATOR_HOST)) {
    throw new Error(
      "Refusing to run: set FIREBASE_AUTH_EMULATOR_HOST and FIRESTORE_EMULATOR_HOST to local emulator addresses "
        + "(e.g. 127.0.0.1:9099 and 127.0.0.1:8080).",
    );
  }
  if (!projectId.startsWith("demo-")) {
    throw new Error("Refusing to run: the project id must start with 'demo-', so it can never be a real project.");
  }
  if (process.env.GOOGLE_APPLICATION_CREDENTIALS) {
    throw new Error("Refusing to run: unset GOOGLE_APPLICATION_CREDENTIALS; the demo seed is for the emulators only.");
  }
}

async function upsertAccount(email: string, role: string): Promise<UserRecord> {
  const auth = getAuth();
  let user: UserRecord;
  try {
    user = await auth.getUserByEmail(email);
    user = await auth.updateUser(user.uid, { password: DEMO_PASSWORD, disabled: false });
  } catch (error) {
    if ((error as { code?: unknown }).code !== "auth/user-not-found") throw error;
    user = await auth.createUser({ email, password: DEMO_PASSWORD });
  }
  await auth.setCustomUserClaims(user.uid, { role });
  await getFirestore().collection("users").doc(user.uid).set(
    { role, createdAt: FieldValue.serverTimestamp() },
    { merge: false },
  );
  return user;
}

async function main(): Promise<void> {
  const projectId = parseProject(process.argv.slice(2));
  requireLocalEmulators(projectId);
  initializeApp({ projectId });
  const db = getFirestore();

  await db.collection("config").doc("adminSecurity").set({ mfaRequired: false });

  const admin = await upsertAccount(ACCOUNTS.admin.email, ACCOUNTS.admin.role);
  const survivor = await upsertAccount(ACCOUNTS.survivor.email, ACCOUNTS.survivor.role);
  const trusted = await upsertAccount(ACCOUNTS.trusted.email, ACCOUNTS.trusted.role);

  await db.collection("staffProfiles").doc(admin.uid).set({
    displayName: "Demo Staff",
    title: "Support worker",
    phone: "+1 555 0100",
    email: ACCOUNTS.admin.email,
    updatedAt: FieldValue.serverTimestamp(),
  });
  // Same result as the assignSupportStaff callable.
  await db.collection("userStatus").doc(survivor.uid).set(
    { status: "safe", assignedStaffUid: admin.uid, updatedAt: FieldValue.serverTimestamp() },
    { merge: true },
  );
  await db.collection("auditLog").doc().set({
    action: "seedDemo",
    actorUid: null,
    targetUid: survivor.uid,
    staffUid: admin.uid,
    at: FieldValue.serverTimestamp(),
  });

  console.log(`Seeded local emulators for ${projectId}.`);
  console.log("config/adminSecurity.mfaRequired = false (emulator demo only)");
  console.log(`Demo password for every account: ${DEMO_PASSWORD}`);
  console.log(`  admin    ${ACCOUNTS.admin.email}  ${admin.uid}`);
  console.log(`  survivor ${ACCOUNTS.survivor.email}  ${survivor.uid}`);
  console.log(`  trusted  ${ACCOUNTS.trusted.email}  ${trusted.uid}`);
  console.log("Next: pair the survivor and trusted accounts in the app with an invite code.");
}

main().catch((error: unknown) => {
  console.error(`Failed: ${error instanceof Error ? error.message : "unknown error"}`);
  process.exit(1);
});
