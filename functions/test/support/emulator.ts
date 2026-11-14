/**
 * Shared setup for tests that run inside `firebase emulators:exec`.
 * Test accounts use fake example.test addresses only (design doc 4.1).
 */
import { getApps as getAdminApps, initializeApp as initializeAdminApp } from "firebase-admin/app";
import { randomUUID } from "node:crypto";
import { getFirestore as getAdminFirestore } from "firebase-admin/firestore";
import { FirebaseApp, initializeApp } from "firebase/app";
import { Auth, connectAuthEmulator, getAuth, signInWithEmailAndPassword } from "firebase/auth";
import { connectFunctionsEmulator, Functions, getFunctions } from "firebase/functions";

export const PROJECT_ID = "demo-deals";
export const REGION = "northamerica-northeast1";
export const TEST_PASSWORD = "fake-password-123";

const AUTH_HOST = process.env.FIREBASE_AUTH_EMULATOR_HOST ?? "127.0.0.1:9099";
const FIRESTORE_HOST = process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:8080";
const FUNCTIONS_PORT = Number(process.env.FUNCTIONS_PORT ?? 15001);

/** Admin SDK Firestore, for checking and seeding data behind the functions. */
export function adminDb() {
  if (getAdminApps().length === 0) {
    initializeAdminApp({ projectId: PROJECT_ID, storageBucket: `${PROJECT_ID}.appspot.com` });
  }
  return getAdminFirestore();
}

// Admin-side Auth goes through the Auth emulator's REST API: firebase-admin/auth
// depends on the ESM-only `jose`, which Jest cannot load on Node 22.
async function authAdminRequest(path: string, body: object): Promise<Record<string, unknown>> {
  const response = await fetch(`http://${AUTH_HOST}/identitytoolkit.googleapis.com/v1/projects/${PROJECT_ID}/${path}`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer owner" },
    body: JSON.stringify(body),
  });
  if (!response.ok) {
    throw new Error(`Auth emulator ${path} failed: ${response.status}`);
  }
  return (await response.json()) as Record<string, unknown>;
}

export async function setClaims(uid: string, claims: object): Promise<void> {
  await authAdminRequest("accounts:update", { localId: uid, customAttributes: JSON.stringify(claims) });
}

/** The account's stored custom claims, or undefined if it has none. */
export async function getClaims(uid: string): Promise<Record<string, unknown> | undefined> {
  const result = await authAdminRequest("accounts:lookup", { localId: [uid] });
  const [user] = result.users as { customAttributes?: string }[];
  return user.customAttributes ? JSON.parse(user.customAttributes) : undefined;
}

/** Whether the Auth emulator still has an account with this uid. */
export async function accountExists(uid: string): Promise<boolean> {
  const result = await authAdminRequest("accounts:lookup", { localId: [uid] });
  return Array.isArray(result.users) && result.users.length > 0;
}

export interface Client {
  app: FirebaseApp;
  auth: Auth;
  functions: Functions;
}

export function client(): Client {
  const app = initializeApp({ projectId: PROJECT_ID, apiKey: "fake-api-key" }, `client-${randomUUID()}`);
  const auth = getAuth(app);
  connectAuthEmulator(auth, `http://${AUTH_HOST}`, { disableWarnings: true });
  const functions = getFunctions(app, REGION);
  connectFunctionsEmulator(functions, "127.0.0.1", FUNCTIONS_PORT);
  return { app, auth, functions };
}

let accountCounter = 0;

export function fakeEmail(label: string): string {
  accountCounter += 1;
  return `${label}-${accountCounter}@example.test`;
}

/** Creates an account without signing in, optionally with a role claim. */
export async function createAccount(label: string, role?: string): Promise<{ uid: string; email: string }> {
  const email = fakeEmail(label);
  const { localId } = await authAdminRequest("accounts", { email, password: TEST_PASSWORD });
  const uid = localId as string;
  if (role !== undefined) {
    await setClaims(uid, { role });
  }
  return { uid, email };
}

/** Creates an account and signs the client in as it, so its token carries the claim. */
export async function signInAs(c: Client, label: string, role?: string): Promise<string> {
  const { uid, email } = await createAccount(label, role);
  await signInWithEmailAndPassword(c.auth, email, TEST_PASSWORD);
  return uid;
}

export async function clearEmulators(): Promise<void> {
  const responses = await Promise.all([
    fetch(`http://${AUTH_HOST}/emulator/v1/projects/${PROJECT_ID}/accounts`, { method: "DELETE" }),
    fetch(`http://${FIRESTORE_HOST}/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`, {
      method: "DELETE",
    }),
  ]);
  for (const response of responses) {
    if (!response.ok) {
      throw new Error(`Clearing emulator data failed: ${response.status}`);
    }
  }
}

/** Asserts that a callable rejected with the given code, e.g. "permission-denied". */
export async function expectCallableError(call: Promise<unknown>, code: string): Promise<void> {
  await expect(call).rejects.toMatchObject({ code: `functions/${code}` });
}

/** Sets config/adminSecurity.mfaRequired, or deletes the doc when given null (MFA required). */
export async function setAdminMfaRequired(value: boolean | null): Promise<void> {
  const ref = adminDb().collection("config").doc("adminSecurity");
  if (value === null) {
    await ref.delete();
  } else {
    await ref.set({ mfaRequired: value });
  }
}

function base64UrlJson(value: unknown): string {
  return Buffer.from(JSON.stringify(value)).toString("base64url");
}

/**
 * Calls a callable as the signed-in user with `firebase.sign_in_second_factor` added
 * to the ID token. Auth emulator tokens are unsigned (alg "none") and the Admin SDK
 * skips signature checks against the emulator, so the claim can be added here; this
 * only works against the emulators.
 */
export async function callWithSecondFactor(c: Client, name: string, data: unknown): Promise<unknown> {
  const user = c.auth.currentUser;
  if (!user) throw new Error("Sign in first.");
  const [header, payload] = (await user.getIdToken()).split(".");
  const claims = JSON.parse(Buffer.from(payload, "base64url").toString("utf8"));
  claims.firebase = { ...claims.firebase, sign_in_second_factor: "totp" };
  const token = `${header}.${base64UrlJson(claims)}.`;
  const response = await fetch(`http://127.0.0.1:${FUNCTIONS_PORT}/${PROJECT_ID}/${REGION}/${name}`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
    body: JSON.stringify({ data }),
  });
  const body = (await response.json()) as { result?: unknown; error?: { status: string; message: string } };
  if (body.error) {
    // Same shape as the client SDK's error code, e.g. "functions/permission-denied".
    throw Object.assign(new Error(body.error.message), {
      code: `functions/${body.error.status.toLowerCase().replace(/_/g, "-")}`,
    });
  }
  return body.result;
}
