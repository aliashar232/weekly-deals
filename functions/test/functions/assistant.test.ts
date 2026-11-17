import { createHash } from "node:crypto";
import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { adminDb, clearEmulators, Client, client, expectCallableError, signInAs } from "../support/emulator";

let c: Client;
const call = (data: unknown) => httpsCallable(c.functions, "askAssistant")(data);
beforeAll(() => {
  if (!process.env.FIRESTORE_EMULATOR_HOST || !process.env.FIREBASE_AUTH_EMULATOR_HOST) throw new Error("Isolated emulators required");
  c = client();
});
beforeEach(async () => { await signOut(c.auth); await clearEmulators(); });
afterAll(async () => { await deleteApp(c.app); });

it("rejects unsigned requests before reading a secret or contacting Google", async () => {
  await expectCallableError(call({ mode: "guide", topic: "pairing" }), "unauthenticated");
});
it("rejects private text and extra data even for a signed-in account", async () => {
  await signInAs(c, "assistant-privacy", "survivor");
  await expectCallableError(call({ mode: "guide", question: "private text" }), "invalid-argument");
  await expectCallableError(call({ mode: "guide", topic: "pairing", location: "private" }), "invalid-argument");
  expect((await adminDb().collection("assistantQuota").get()).empty).toBe(true);
});
it("enforces per-account and global caps before making a provider request", async () => {
  const uid = await signInAs(c, "assistant-quota", "survivor");
  const day = new Date().toISOString().slice(0, 10);
  const hash = createHash("sha256").update(uid).digest("hex");
  const user = adminDb().doc(`assistantQuota/${day}/users/${hash}`);
  const total = adminDb().doc(`assistantQuota/${day}`);
  await user.set({ count: 6 });
  await expectCallableError(call({ mode: "guide", topic: "notes" }), "resource-exhausted");
  await user.set({ count: 0 });
  await total.set({ count: 40 });
  await expectCallableError(call({ mode: "shopping", question: "Compare headphones" }), "resource-exhausted");
  expect((await user.get()).get("count")).toBe(0);
});
