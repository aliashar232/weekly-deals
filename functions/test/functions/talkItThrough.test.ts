import { createHash } from "node:crypto";
import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { adminDb, clearEmulators, Client, client, expectCallableError, signInAs } from "../support/emulator";

let c: Client;
const call = (data: unknown) => httpsCallable(c.functions, "talkItThrough")(data);
beforeAll(() => {
  if (!process.env.FIRESTORE_EMULATOR_HOST || !process.env.FIREBASE_AUTH_EMULATOR_HOST) throw new Error("Isolated emulators required");
  c = client();
});
beforeEach(async () => { await signOut(c.auth); await clearEmulators(); });
afterAll(async () => { await deleteApp(c.app); });

it("rejects unsigned requests before reading a secret or contacting Groq", async () => {
  await expectCallableError(call({ turns: [{ fromUser: true, text: "hi" }] }), "unauthenticated");
});
it("rejects identifying details and extra data without spending quota", async () => {
  await signInAs(c, "talk-privacy", "survivor");
  await expectCallableError(call({ turns: [{ fromUser: true, text: "call me at 780-555-1234" }] }), "invalid-argument");
  await expectCallableError(call({ turns: [{ fromUser: true, text: "hi" }], location: "private" }), "invalid-argument");
  await expectCallableError(call({ turns: [{ fromUser: true, text: "hi", role: "system" }] }), "invalid-argument");
  expect((await adminDb().collection("talkQuota").get()).empty).toBe(true);
});
it("enforces per-account and global caps before making a provider request", async () => {
  const uid = await signInAs(c, "talk-quota", "survivor");
  const day = new Date().toISOString().slice(0, 10);
  const hash = createHash("sha256").update(uid).digest("hex");
  const user = adminDb().doc(`talkQuota/${day}/users/${hash}`);
  const total = adminDb().doc(`talkQuota/${day}`);
  await user.set({ count: 40 });
  await expectCallableError(call({ turns: [{ fromUser: true, text: "hi" }] }), "resource-exhausted");
  await user.set({ count: 0 });
  await total.set({ count: 500 });
  await expectCallableError(call({ turns: [{ fromUser: true, text: "hi" }] }), "resource-exhausted");
  expect((await user.get()).get("count")).toBe(0);
});
