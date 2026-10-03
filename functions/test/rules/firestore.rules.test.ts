import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
  RulesTestEnvironment,
} from "@firebase/rules-unit-testing";
import { PROJECT_ID } from "../support/emulator";

let testEnv: RulesTestEnvironment;

const ALICE = "alice-uid";
const BOB = "bob-uid";
const ADMIN = "admin-uid";

const asSurvivor = (uid: string) => testEnv.authenticatedContext(uid, { role: "survivor" }).firestore();
const asAdmin = () => testEnv.authenticatedContext(ADMIN, { role: "admin" }).firestore();
const asSignedOut = () => testEnv.unauthenticatedContext().firestore();

beforeAll(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules: readFileSync(resolve(__dirname, "../../../firebase/firestore.rules"), "utf8") },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.doc(`users/${ALICE}`).set({ role: "survivor", createdAt: new Date(0) });
    await db.doc(`users/${BOB}`).set({ role: "trusted", createdAt: new Date(0) });
    await db.doc(`users/${ADMIN}`).set({ role: "admin", createdAt: new Date(0) });
    await db.doc("auditLog/entry-1").set({ action: "setAdminRole", actorUid: ADMIN, targetUid: BOB, at: new Date(0) });
  });
});

afterAll(async () => {
  await testEnv.cleanup();
});

describe("users/{uid}", () => {
  it("lets a user read their own doc", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc(`users/${ALICE}`).get());
  });

  it("stops a user reading another user's doc", async () => {
    await assertFails(asSurvivor(ALICE).doc(`users/${BOB}`).get());
  });

  it("stops a user listing the users collection", async () => {
    await assertFails(asSurvivor(ALICE).collection("users").get());
  });

  it("stops a signed-out caller reading any doc", async () => {
    await assertFails(asSignedOut().doc(`users/${ALICE}`).get());
  });

  it("lets an admin read any user doc and list them all", async () => {
    await assertSucceeds(asAdmin().doc(`users/${ALICE}`).get());
    await assertSucceeds(asAdmin().collection("users").get());
  });

  it("stops a user creating their own doc", async () => {
    const db = testEnv.authenticatedContext("new-uid").firestore();
    await assertFails(db.doc("users/new-uid").set({ role: "survivor", createdAt: new Date() }));
  });

  it("stops a user writing their own role", async () => {
    const db = asSurvivor(ALICE);
    await assertFails(db.doc(`users/${ALICE}`).update({ role: "admin" }));
    await assertFails(db.doc(`users/${ALICE}`).set({ role: "admin", createdAt: new Date(0) }));
  });

  it("stops a user deleting their own doc", async () => {
    await assertFails(asSurvivor(ALICE).doc(`users/${ALICE}`).delete());
  });

  it("stops a user writing another user's doc", async () => {
    await assertFails(asSurvivor(ALICE).doc(`users/${BOB}`).update({ role: "survivor" }));
  });

  it("stops an admin writing user docs directly", async () => {
    const db = asAdmin();
    await assertFails(db.doc(`users/${BOB}`).update({ role: "admin" }));
    await assertFails(db.doc("users/other-uid").set({ role: "admin", createdAt: new Date() }));
    await assertFails(db.doc(`users/${ALICE}`).delete());
  });

  it("stops a signed-out caller writing", async () => {
    await assertFails(asSignedOut().doc("users/anyone").set({ role: "admin" }));
  });
});

describe("auditLog", () => {
  it("lets an admin read the audit log", async () => {
    await assertSucceeds(asAdmin().collection("auditLog").get());
  });

  it("stops non-admins reading the audit log", async () => {
    await assertFails(asSurvivor(ALICE).collection("auditLog").get());
    await assertFails(testEnv.authenticatedContext(BOB, { role: "trusted" }).firestore().doc("auditLog/entry-1").get());
    await assertFails(asSignedOut().doc("auditLog/entry-1").get());
  });

  it("stops everyone writing the audit log", async () => {
    await assertFails(asAdmin().collection("auditLog").add({ action: "fake" }));
    await assertFails(asAdmin().doc("auditLog/entry-1").delete());
    await assertFails(asSurvivor(ALICE).collection("auditLog").add({ action: "fake" }));
  });
});

describe("default deny", () => {
  it("denies reads and writes to collections without rules", async () => {
    for (const db of [asSurvivor(ALICE), asAdmin(), asSignedOut()]) {
      await assertFails(db.doc("pairings/any").get());
      await assertFails(db.doc("pairings/any").set({ survivorUid: ALICE }));
      await assertFails(db.doc(`users/${ALICE}/private/profile`).get());
    }
  });
});
