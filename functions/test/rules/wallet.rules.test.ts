import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { assertFails, assertSucceeds, initializeTestEnvironment, RulesTestEnvironment } from "@firebase/rules-unit-testing";
import { PROJECT_ID } from "../support/emulator";

/** Sandbox wallet ledger (backlog 46.2): the owning survivor reads, no client writes. */
let env: RulesTestEnvironment;
const wallet = "wallets/owner";
const transaction = "wallets/owner/transactions/tx-1";
const as = (uid: string, claims: Record<string, unknown> = {}) => env.authenticatedContext(uid, claims).firestore();
const owner = () => as("owner"); // App-created accounts carry their role in users/{uid}, not a claim.
const admin = () => as("admin", { role: "admin", firebase: { sign_in_provider: "password", sign_in_second_factor: "totp" } });

beforeAll(async () => {
  env = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules: readFileSync(resolve(__dirname, "../../../firebase/firestore.rules"), "utf8") },
  });
});

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc("users/owner").set({ role: "survivor" });
    await db.doc("users/other").set({ role: "survivor" });
    await db.doc("users/viewer").set({ role: "trusted" });
    await db.doc("pairings/owner:viewer").set({ survivorUid: "owner", trustedUid: "viewer", status: "accepted" });
    await db.doc(wallet).set({ balanceCents: 1250, currency: "CAD", updatedAt: new Date(0) });
    await db.doc(transaction).set({ amountCents: 1250, type: "sandbox_topup", createdAt: new Date(0), clientTxId: "client-tx-1" });
  });
});

afterAll(async () => {
  await env.cleanup();
});

it("lets the owning survivor read the wallet and list its transactions", async () => {
  await assertSucceeds(owner().doc(wallet).get());
  await assertSucceeds(owner().doc(transaction).get());
  await assertSucceeds(owner().collection(`${wallet}/transactions`).orderBy("createdAt", "desc").limit(50).get());
});

it("lets a legacy survivor with only a role claim read their wallet", async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc("users/owner").delete();
  });
  await assertSucceeds(as("owner", { role: "survivor" }).doc(wallet).get());
});

it("denies other survivors, paired trusted contacts, admins and signed-out callers", async () => {
  for (const db of [as("other"), as("viewer"), admin(), env.unauthenticatedContext().firestore()]) {
    await assertFails(db.doc(wallet).get());
    await assertFails(db.doc(transaction).get());
    await assertFails(db.collection(`${wallet}/transactions`).get());
  }
  await assertFails(admin().collectionGroup("transactions").get());
});

it("denies the owner after their stored role is no longer survivor", async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc("users/owner").set({ role: "trusted" });
  });
  await assertFails(as("owner", { role: "survivor" }).doc(wallet).get());
});

it("denies every client write, including the owner's", async () => {
  for (const db of [owner(), as("other"), admin()]) {
    await assertFails(db.doc(wallet).set({ balanceCents: 999_999, currency: "CAD", updatedAt: new Date(0) }));
    await assertFails(db.doc(wallet).update({ balanceCents: 999_999 }));
    await assertFails(db.doc(wallet).delete());
    await assertFails(db.doc(transaction).delete());
    await assertFails(db.doc("wallets/owner/transactions/forged").set({ amountCents: 50_000, type: "sandbox_topup" }));
  }
  await assertFails(owner().doc("wallets/brand-new").set({ balanceCents: 1 }));
});
