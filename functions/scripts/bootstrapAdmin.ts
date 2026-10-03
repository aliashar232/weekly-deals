/**
 * Creates the very first admin account (design doc 3.2.4: admin accounts are
 * created only by the support organization). Run manually by the organization;
 * see functions/README.md. Later admins are granted with the setAdminRole callable.
 *
 * The email and password are typed at a prompt, never passed as arguments, so
 * they stay out of shell history. Only the new uid is printed.
 */
import { createInterface } from "node:readline";
import { Writable } from "node:stream";
import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, getFirestore } from "firebase-admin/firestore";

const MIN_PASSWORD_LENGTH = 12;

function parseArgs(argv: string[]): { projectId: string; allowAdditional: boolean } {
  let projectId: string | undefined;
  let allowAdditional = false;
  for (let i = 0; i < argv.length; i++) {
    if (argv[i] === "--project") {
      projectId = argv[++i];
    } else if (argv[i] === "--allow-additional") {
      allowAdditional = true;
    } else {
      throw new Error(`Unknown argument: ${argv[i]}`);
    }
  }
  if (!projectId) {
    throw new Error("Usage: npm run bootstrap-admin -- --project <project-id> [--allow-additional]");
  }
  return { projectId, allowAdditional };
}

/**
 * One readline interface for all prompts, with echo turned off for hidden ones.
 * Lines are queued so piped input works too, and end of input is an error.
 */
function createPrompter() {
  let muted = false;
  const output = new Writable({
    write(chunk, encoding, callback) {
      if (!muted) process.stdout.write(chunk, encoding);
      callback();
    },
  });
  const rl = createInterface({ input: process.stdin, output, terminal: true });
  const lines: string[] = [];
  let waiting: { resolve: (line: string) => void; reject: (error: Error) => void } | undefined;
  let ended = false;
  rl.on("line", (line) => {
    if (waiting) {
      waiting.resolve(line);
      waiting = undefined;
    } else {
      lines.push(line);
    }
  });
  rl.on("close", () => {
    ended = true;
    waiting?.reject(new Error("Input ended before all answers were given."));
  });

  return {
    async ask(question: string, hidden = false): Promise<string> {
      process.stdout.write(question);
      muted = hidden;
      try {
        const queued = lines.shift();
        if (queued !== undefined) return queued;
        if (ended) throw new Error("Input ended before all answers were given.");
        return await new Promise<string>((resolve, reject) => {
          waiting = { resolve, reject };
        });
      } finally {
        muted = false;
        if (hidden) process.stdout.write("\n");
      }
    },
    close: () => rl.close(),
  };
}

async function adminExists(): Promise<boolean> {
  let pageToken: string | undefined;
  do {
    const page = await getAuth().listUsers(1000, pageToken);
    if (page.users.some((user) => user.customClaims?.role === "admin")) return true;
    pageToken = page.pageToken;
  } while (pageToken);
  return false;
}

async function main(): Promise<void> {
  const { projectId, allowAdditional } = parseArgs(process.argv.slice(2));
  const emulator = Boolean(process.env.FIREBASE_AUTH_EMULATOR_HOST);
  if (emulator !== Boolean(process.env.FIRESTORE_EMULATOR_HOST)) {
    throw new Error("Set both FIREBASE_AUTH_EMULATOR_HOST and FIRESTORE_EMULATOR_HOST, or neither.");
  }
  if (!emulator && !process.env.GOOGLE_APPLICATION_CREDENTIALS) {
    throw new Error("Set GOOGLE_APPLICATION_CREDENTIALS to the service-account key file.");
  }
  console.log(`Target: ${emulator ? "local emulators" : "Firebase project"} ${projectId}`);

  initializeApp({ projectId });
  const auth = getAuth();
  const db = getFirestore();

  if (!allowAdditional && (await adminExists())) {
    throw new Error("An admin already exists. Use the setAdminRole function, or pass --allow-additional.");
  }

  const prompter = createPrompter();
  let email: string;
  let password: string;
  try {
    email = (await prompter.ask("Admin email: ")).trim();
    password = await prompter.ask(`Password (at least ${MIN_PASSWORD_LENGTH} characters): `, true);
    const confirmation = await prompter.ask("Repeat password: ", true);
    if (!email.includes("@")) throw new Error("That is not an email address.");
    if (password.length < MIN_PASSWORD_LENGTH) throw new Error("Password is too short.");
    if (password !== confirmation) throw new Error("Passwords do not match.");
  } finally {
    prompter.close();
  }

  // A dedicated new account only: never promote an existing (possibly survivor) account.
  let uid: string;
  try {
    uid = (await auth.createUser({ email, password })).uid;
  } catch (error) {
    if ((error as { code?: unknown }).code === "auth/email-already-exists") {
      throw new Error("An account with that email already exists. Use a new address for the admin account.");
    }
    throw error;
  }

  try {
    const batch = db.batch();
    batch.create(db.collection("users").doc(uid), { role: "admin", createdAt: FieldValue.serverTimestamp() });
    batch.create(db.collection("auditLog").doc(), {
      action: "bootstrapAdmin",
      actorUid: null,
      targetUid: uid,
      at: FieldValue.serverTimestamp(),
    });
    await batch.commit();
    await auth.setCustomUserClaims(uid, { role: "admin" });
  } catch (error) {
    // Leave nothing half-created.
    await auth.deleteUser(uid).catch(() => undefined);
    await db.collection("users").doc(uid).delete().catch(() => undefined);
    throw error;
  }

  console.log(`Created admin account ${uid}.`);
  console.log("Next: sign in as this admin and enroll an authenticator app (TOTP).");
}

main().catch((error: unknown) => {
  // Print only the message: some errors include the request, which holds the email.
  console.error(`Failed: ${error instanceof Error ? error.message : "unknown error"}`);
  process.exit(1);
});
