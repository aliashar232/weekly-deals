import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { assertFails, initializeTestEnvironment, RulesTestEnvironment } from "@firebase/rules-unit-testing";
import { PROJECT_ID } from "../support/emulator";

/**
 * Escalation (backlog 45.2): the survivor's contact ranking and an alert's waiting contacts are
 * server-only. No client, not even the survivor or an admin, may read or write them, so a contact
 * can never learn where they are ranked.
 */
let env: RulesTestEnvironment;
const order = "escalationOrders/owner";
const waiting = "alertEscalations/alert-1";
const as = (uid: string, claims: Record<string, unknown> = {}) => env.authenticatedContext(uid, claims).firestore();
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
    await db.doc("users/first").set({ role: "trusted" });
    await db.doc("users/second").set({ role: "trusted" });
    await db.doc("pairings/owner:first").set({ survivorUid: "owner", trustedUid: "first", status: "accepted" });
    await db.doc("pairings/owner:second").set({ survivorUid: "owner", trustedUid: "second", status: "accepted" });
    await db.doc(order).set({ order: ["first", "second"], updatedAt: new Date(0) });
    await db.doc("alerts/alert-1").set({ survivorUid: "owner", status: "active", recipientUids: ["first"], acknowledgements: {} });
    await db.doc(waiting).set({ survivorUid: "owner", queue: ["second"], nextEscalationAt: new Date(0) });
  });
});

afterAll(async () => {
  await env.cleanup();
});

it("lets nobody read the ranking or the waiting contacts", async () => {
  for (const db of [as("owner"), as("first"), as("second"), admin(), env.unauthenticatedContext().firestore()]) {
    await assertFails(db.doc(order).get());
    await assertFails(db.collection("escalationOrders").get());
    await assertFails(db.doc(waiting).get());
    await assertFails(db.collection("alertEscalations").get());
  }
});

it("lets nobody write them, so the ranking can only change through setEscalationOrder", async () => {
  for (const db of [as("owner"), as("first"), admin()]) {
    await assertFails(db.doc(order).set({ order: ["second"] }));
    await assertFails(db.doc(waiting).update({ queue: [] }));
    await assertFails(db.doc(waiting).delete());
  }
});

it("still lets no contact acknowledge by writing the alert directly", async () => {
  await assertFails(as("first").doc("alerts/alert-1").update({ "acknowledgements.first": new Date() }));
});
