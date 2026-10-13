import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
  RulesTestEnvironment,
} from "@firebase/rules-unit-testing";
import { serverTimestamp } from "firebase/firestore";
import { PROJECT_ID } from "../support/emulator";

/** Reviewer attack tests for backlog Story 3 (liveLocations). */
const RULES_FILE = "../../../firebase/firestore.rules";

let testEnv: RulesTestEnvironment;

const ALICE = "alice-uid"; // survivor, viewer BOB
const ERIN = "erin-uid"; // survivor, viewer DAVE
const BOB = "bob-uid";
const DAVE = "dave-uid";
const MALLORY = "mallory-uid";
const ADMIN = "admin-uid";

const survivor = (uid: string) => testEnv.authenticatedContext(uid, { role: "survivor" }).firestore();
const trusted = (uid: string) => testEnv.authenticatedContext(uid, { role: "trusted" }).firestore();
const adminNoMfa = () =>
  testEnv.authenticatedContext(ADMIN, { role: "admin", firebase: { sign_in_provider: "password" } }).firestore();
const signedOut = () => testEnv.unauthenticatedContext().firestore();

beforeAll(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules: readFileSync(resolve(__dirname, RULES_FILE), "utf8") },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    const base = { latitude: 1, longitude: 2, accuracyMeters: 3, updatedAt: new Date(0) };
    await db.doc(`liveLocations/${ALICE}`).set({ ...base, viewers: [BOB] });
    await db.doc(`liveLocations/${ERIN}`).set({ ...base, viewers: [DAVE] });
    await db.doc(`liveLocations/${MALLORY}`).set({ ...base }); // no viewers field
  });
});

afterAll(async () => {
  await testEnv.cleanup();
});

describe("review attacks: liveLocations", () => {
  it("owner cannot create/overwrite/merge in an extra viewer or extra fields", async () => {
    const db = survivor(ALICE);
    const doc = db.doc(`liveLocations/${ALICE}`);
    await assertFails(doc.set({ latitude: 1, longitude: 2, accuracyMeters: 3, viewers: [BOB, MALLORY], updatedAt: serverTimestamp() }));
    await assertFails(doc.set({ viewers: [BOB, MALLORY] }, { merge: true }));
    await assertFails(doc.update({ viewers: [MALLORY] }));
    await assertFails(doc.update({ spy: true }));
    // A survivor with no doc yet cannot bootstrap one either.
    await assertFails(survivor("new-survivor").doc("liveLocations/new-survivor").set({ viewers: [MALLORY] }));
  });

  it("trusted contact of another survivor cannot read, list or write Alice's location", async () => {
    const dave = trusted(DAVE);
    await assertSucceeds(dave.doc(`liveLocations/${ERIN}`).get());
    await assertFails(dave.doc(`liveLocations/${ALICE}`).get());
    await assertFails(dave.collection("liveLocations").get());
    await assertFails(dave.collection("liveLocations").where("viewers", "array-contains", BOB).get());
    await assertFails(dave.doc(`liveLocations/${ALICE}`).update({ viewers: [BOB, DAVE] }));
    await assertFails(dave.doc(`liveLocations/${ALICE}`).set({ viewers: [DAVE] }, { merge: true }));
  });

  it("a viewer may query only docs they are listed in", async () => {
    const res = await assertSucceeds(trusted(BOB).collection("liveLocations").where("viewers", "array-contains", BOB).get());
    expect(res.docs.map((d) => d.id)).toEqual([ALICE]);
  });

  it("a stranger cannot read a doc with no viewers field, nor delete one", async () => {
    await assertFails(trusted(BOB).doc(`liveLocations/${MALLORY}`).get());
    await assertFails(survivor(ALICE).doc(`liveLocations/${ERIN}`).delete());
  });

  it("signed-out caller cannot read or list", async () => {
    await assertFails(signedOut().doc(`liveLocations/${ALICE}`).get());
    await assertFails(signedOut().collection("liveLocations").get());
  });

  it("admin without MFA is denied when config is missing, or set in a different config doc", async () => {
    await assertFails(adminNoMfa().doc(`liveLocations/${ALICE}`).get());
    await assertFails(adminNoMfa().collection("liveLocations").get());
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc("config/other").set({ mfaRequired: false });
    });
    await assertFails(adminNoMfa().doc(`liveLocations/${ALICE}`).get());
  });

  it("no client can switch MFA off or forge an accepted pairing to become a viewer", async () => {
    for (const db of [survivor(ALICE), trusted(MALLORY), adminNoMfa()]) {
      await assertFails(db.doc("config/adminSecurity").set({ mfaRequired: false }));
      await assertFails(db.doc("pairings/forged").set({ survivorUid: ALICE, trustedUid: MALLORY, status: "accepted" }));
    }
  });

  it("a forged 'trusted' role claim alone grants nothing", async () => {
    await assertFails(trusted(MALLORY).doc(`liveLocations/${ALICE}`).get());
    await assertFails(testEnv.authenticatedContext(MALLORY, { role: "admin" }).firestore().doc(`liveLocations/${ALICE}`).get());
  });
});
