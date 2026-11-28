import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { assertFails, assertSucceeds, initializeTestEnvironment, RulesTestEnvironment } from "@firebase/rules-unit-testing";
import { deleteField, doc, getDoc, getDocs, collection, serverTimestamp, setDoc, updateDoc, deleteDoc } from "firebase/firestore";
import { PROJECT_ID } from "../support/emulator";

/**
 * Check-in intakes (#127): the owner creates and may change only the safe contact; the owner never
 * reads it back; support staff (staffProfiles) read and triage; the tier only goes up; no deletes.
 */
let env: RulesTestEnvironment;
const as = (uid: string) => env.authenticatedContext(uid).firestore();
const path = "intakes/intake-1";

const newIntake = (ownerUid = "owner", overrides: Record<string, unknown> = {}) => ({
  ownerUid,
  answers: { q1: "yes", q2: "no", q3: "unsure", q4: "skip" },
  tier: "priority",
  triggeredRules: ["fear-of-harm"],
  safeContact: { mode: "call_text", phone: "780-555-0100", safeTimes: "weekdays 9-11" },
  status: "new",
  createdAt: serverTimestamp(),
  updatedAt: serverTimestamp(),
  version: 1,
  ...overrides,
});

beforeAll(async () => {
  env = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules: readFileSync(resolve(__dirname, "../../../firebase/firestore.rules"), "utf8") },
  });
});

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), "staffProfiles/staff"), { displayName: "Fictional Staff" });
  });
});

afterAll(async () => { await env.cleanup(); });

const seed = async (data: Record<string, unknown> = {}) => env.withSecurityRulesDisabled(async (ctx) => {
  await setDoc(doc(ctx.firestore(), path), {
    ...newIntake(), createdAt: new Date(0), updatedAt: new Date(0), ...data,
  });
});

describe("creating an intake", () => {
  it("lets a signed-in survivor create their own new intake", async () => {
    await assertSucceeds(setDoc(doc(as("owner"), path), newIntake()));
  });
  it("rejects signed-out users, someone else's ownerUid and a non-new status", async () => {
    await assertFails(setDoc(doc(env.unauthenticatedContext().firestore(), path), newIntake()));
    await assertFails(setDoc(doc(as("owner"), path), newIntake("someone-else")));
    for (const status of ["claimed", "contacted", "closed"]) {
      await assertFails(setDoc(doc(as("owner"), path), newIntake("owner", { status })));
    }
  });
  it("rejects claimedBy, extra fields, client-chosen times and the wrong version", async () => {
    await assertFails(setDoc(doc(as("owner"), path), newIntake("owner", { claimedBy: "owner" })));
    await assertFails(setDoc(doc(as("owner"), path), newIntake("owner", { notes: "private" })));
    await assertFails(setDoc(doc(as("owner"), path), newIntake("owner", { createdAt: new Date(0) })));
    await assertFails(setDoc(doc(as("owner"), path), newIntake("owner", { version: 2 })));
  });
  it("validates answers, tier, triggered rules and the safe contact", async () => {
    const bad: Record<string, unknown>[] = [
      { answers: { q1: "maybe" } },
      { answers: { q11: "yes" } },
      { answers: "yes" },
      { tier: "critical" },
      { triggeredRules: "fear" },
      { triggeredRules: Array.from({ length: 21 }, (_, i) => `r${i}`) },
      { safeContact: { mode: "carrier_pigeon" } },
      { safeContact: { mode: "call_text" } },
      { safeContact: { mode: "code_word" } },
      { safeContact: { mode: "none", address: "private" } },
      { safeContact: { mode: "code_word", codeWord: "x".repeat(41) } },
    ];
    for (const overrides of bad) await assertFails(setDoc(doc(as("owner"), path), newIntake("owner", overrides)));
    await assertSucceeds(setDoc(doc(as("owner"), "intakes/i2"), newIntake("owner", { safeContact: { mode: "code_word", codeWord: "amber" } })));
    await assertSucceeds(setDoc(doc(as("owner"), "intakes/i3"), newIntake("owner", { safeContact: { mode: "none" }, answers: {} })));
  });
});

describe("reading intakes", () => {
  it("lets staff read and list intakes", async () => {
    await seed();
    await assertSucceeds(getDoc(doc(as("staff"), path)));
    await assertSucceeds(getDocs(collection(as("staff"), "intakes")));
  });
  it("never lets the owner or anyone else read them back", async () => {
    await seed();
    await assertFails(getDoc(doc(as("owner"), path)));
    await assertFails(getDoc(doc(as("stranger"), path)));
    await assertFails(getDocs(collection(as("owner"), "intakes")));
  });
});

describe("updating intakes", () => {
  it("lets the owner change only the safe contact", async () => {
    await seed();
    await assertSucceeds(updateDoc(doc(as("owner"), path), { safeContact: { mode: "code_word", codeWord: "amber" }, updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(as("owner"), path), { safeContact: { mode: "call_text" }, updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(as("owner"), path), { tier: "urgent", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(as("owner"), path), { status: "closed", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(as("owner"), path), { "answers.q1": "no", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(as("stranger"), path), { safeContact: { mode: "none" }, updatedAt: serverTimestamp() }));
  });
  it("lets staff claim, move status and raise the tier", async () => {
    await seed();
    await assertSucceeds(updateDoc(doc(as("staff"), path), { status: "claimed", claimedBy: "staff", updatedAt: serverTimestamp() }));
    await assertSucceeds(updateDoc(doc(as("staff"), path), { status: "contacted", tier: "urgent", updatedAt: serverTimestamp() }));
    await assertSucceeds(updateDoc(doc(as("staff"), path), { status: "closed", updatedAt: serverTimestamp() }));
  });
  it("never lowers the tier or lets staff claim for someone else", async () => {
    await seed({ tier: "urgent" });
    await assertFails(updateDoc(doc(as("staff"), path), { tier: "priority", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(as("staff"), path), { claimedBy: "other-staff", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(as("staff"), path), { status: "archived", updatedAt: serverTimestamp() }));
  });
  it("keeps staff away from answers, the safe contact and the owner", async () => {
    await seed();
    await assertFails(updateDoc(doc(as("staff"), path), { "answers.q1": "no", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(as("staff"), path), { safeContact: { mode: "none" }, updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(as("staff"), path), { ownerUid: "staff", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(as("staff"), path), { status: "claimed", updatedAt: new Date(0) }));
  });
  it("allows staff to release a claim", async () => {
    await seed({ status: "claimed", claimedBy: "staff" });
    await assertSucceeds(updateDoc(doc(as("staff"), path), { status: "new", claimedBy: null, updatedAt: serverTimestamp() }));
    await seed({ status: "claimed", claimedBy: "staff" });
    await assertSucceeds(updateDoc(doc(as("staff"), path), { status: "new", claimedBy: deleteField(), updatedAt: serverTimestamp() }));
  });
});

it("never allows deletes", async () => {
  await seed();
  await assertFails(deleteDoc(doc(as("owner"), path)));
  await assertFails(deleteDoc(doc(as("staff"), path)));
});
