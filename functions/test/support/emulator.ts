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
    initializeAdminApp({ projectId: PROJECT_ID });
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
